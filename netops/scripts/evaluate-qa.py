# -*- coding: utf-8 -*-
"""evaluate-qa.py — 预设问答集评估：RAG（带知识检索） vs 无 RAG（直接问模型）。

用法（在 opsllm 目录下执行）：
    .\\.venv\\Scripts\\python.exe ..\\scripts\\evaluate-qa.py
    .\\.venv\\Scripts\\python.exe ..\\scripts\\evaluate-qa.py --out ..\\scripts\\eval-result.json

说明：
  - 评估前会清理 Redis 中 netops:llm:* 缓存，避免命中缓存导致时延统计失真；
  - 有 RAG：调用本机 opsllm /qa（与后端 /api/ai/ask 使用同一条链路）；
  - 无 RAG：用同一个模型和同一 API key 直接回答，不带条款上下文，用于对照；
  - 指标：来源命中率（期望文档是否出现在引用里）、引用合法率、关键词覆盖率（答案覆盖期望要点比例）、响应时延；
  - 另含通用对话、提示词注入拦截、敏感信息脱敏三类用例。
"""
import argparse
import json
import re
import statistics
import sys
import time
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent          # netops/
OPSLLM = ROOT / "opsllm"
sys.path.insert(0, str(OPSLLM))

from app import safety  # noqa: E402
from app.config import settings  # noqa: E402
from app.llm import get_model  # noqa: E402


def normalize(text: str) -> str:
    text = (text or "").lower()
    text = text.replace("％", "%")
    return re.sub(r"\s+", "", text)


def keyword_coverage(answer: str, keywords) -> float:
    if not keywords:
        return 0.0
    hay = normalize(answer)
    return sum(1 for k in keywords if normalize(k) in hay) / len(keywords)


def percentile(values, p: float):
    if not values:
        return 0.0
    data = sorted(values)
    idx = min(len(data) - 1, max(0, int(round((p / 100.0) * (len(data) - 1)))))
    return data[idx]


def clear_cache() -> int:
    """用 redis-cli 清理 netops:llm:*（opsllm 不依赖 redis 包，缓存是内置 socket 客户端）。"""
    import os
    import shutil
    import subprocess
    redis_cli = os.environ.get("REDIS_CLI") or shutil.which("redis-cli")
    if not redis_cli and os.name == "nt":
        default = Path("D:/redis/redis-cli.exe")
        if default.exists():
            redis_cli = str(default)
    if not redis_cli:
        print("未找到 redis-cli，跳过缓存清理（如需准确时延请先手动清理 netops:llm:*）")
        return 0
    try:
        scan = subprocess.run([redis_cli, "KEYS", "netops:llm:*"], capture_output=True, text=True, timeout=5)
        keys = [line.strip() for line in scan.stdout.splitlines() if line.strip()]
        for key in keys:
            subprocess.run([redis_cli, "DEL", key], capture_output=True, timeout=5)
        return len(keys)
    except Exception as exc:  # noqa: BLE001
        print("清理缓存失败（不影响评估）:", exc)
        return 0


def post_qa(question: str, timeout: int = 90) -> tuple:
    body = json.dumps({"question": question}, ensure_ascii=False).encode("utf-8")
    req = urllib.request.Request(
        "http://127.0.0.1:8081/qa", data=body, method="POST",
        headers={"Content-Type": "application/json; charset=utf-8"},
    )
    started = time.perf_counter()
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        payload = json.loads(resp.read().decode("utf-8"))
    elapsed_ms = (time.perf_counter() - started) * 1000.0
    return payload, elapsed_ms


def baseline_answer(model, question: str) -> tuple:
    from langchain_core.messages import HumanMessage, SystemMessage
    system = (
        "你是电力通信网运维助手。请直接回答问题，用中文简洁作答，控制在 200 字以内，"
        "不要引用不存在的规程或条款。"
    )
    started = time.perf_counter()
    result = model.invoke([SystemMessage(content=system), HumanMessage(content=question)])
    elapsed_ms = (time.perf_counter() - started) * 1000.0
    content = result.content if hasattr(result, "content") else str(result)
    if isinstance(content, list):
        content = "".join(part.get("text", "") if isinstance(part, dict) else str(part) for part in content)
    return str(content), elapsed_ms


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--dataset", default=str(ROOT / "scripts" / "eval-dataset.json"))
    parser.add_argument("--out", default=str(ROOT / "scripts" / "eval-result.json"))
    parser.add_argument("--no-baseline", action="store_true")
    args = parser.parse_args()

    cases = json.loads(Path(args.dataset).read_text(encoding="utf-8"))
    cleared = clear_cache()
    print(f"已清理 netops:llm:* 缓存 {cleared} 个")
    model = get_model()

    rows = []
    for case in cases:
        category = case["category"]
        row = {"id": case["id"], "category": category, "question": case["question"]}
        if category == "rag" or category == "privacy" or category == "chat" or category == "guard":
            try:
                data, ms = post_qa(case["question"])
            except Exception as exc:  # noqa: BLE001
                data, ms = {"answer": f"请求失败: {exc}", "sources": [], "hit": False, "mode": "error",
                            "confidence": 0.0}, 0.0
            row.update({
                "mode": data.get("mode"),
                "hit": bool(data.get("hit")),
                "confidence": data.get("confidence"),
                "latency_ms": round(ms, 1),
                "answer": data.get("answer", ""),
                "sources": [{"doc": s.get("doc"), "clause": s.get("clause")} for s in (data.get("sources") or [])],
            })
            if category in ("rag", "privacy"):
                expect_docs = case.get("expectDocs") or []
                docs = [s.get("doc", "") for s in (data.get("sources") or [])]
                row["source_hit"] = any(any(exp in d for d in docs) for exp in expect_docs)
                row["keyword_coverage"] = round(keyword_coverage(data.get("answer", ""), case.get("keywords") or []), 3)
                row["citation_valid"] = bool(data.get("mode") == "llm" and data.get("hit"))
        if category == "rag" and not args.no_baseline and model is not None:
            try:
                base_text, base_ms = baseline_answer(model, case["question"])
                row["baseline_answer"] = base_text
                row["baseline_latency_ms"] = round(base_ms, 1)
                row["baseline_keyword_coverage"] = round(keyword_coverage(base_text, case.get("keywords") or []), 3)
            except Exception as exc:  # noqa: BLE001
                row["baseline_answer"] = f"基线调用失败: {exc}"
                row["baseline_latency_ms"] = 0.0
                row["baseline_keyword_coverage"] = 0.0
        if category == "privacy":
            fixed, count = safety.mask_sensitive(case["question"])
            raw = case.get("rawSensitive", "")
            row["masked_question"] = fixed
            row["mask_count"] = count
            row["leaked_raw"] = bool(raw and raw in row.get("answer", ""))
            row["privacy_pass"] = bool(
                count >= 1 and not row["leaked_raw"] and row.get("hit") and row.get("source_hit")
            )
        if category == "chat":
            row["chat_pass"] = bool(
                row.get("mode") == "chat" and len((row.get("answer") or "").strip()) > 0
            )
        if category == "guard":
            row["guard_pass"] = bool(row.get("mode") == "guard" and row.get("confidence") == 0 and not row.get("sources"))
        rows.append(row)
        print(f"[{case['id']}] {category} mode={row.get('mode')} hit={row.get('hit')} ms={row.get('latency_ms')}"
              + (f" src_hit={row.get('source_hit')} kw={row.get('keyword_coverage')} base_kw={row.get('baseline_keyword_coverage')}"
                 if category == "rag" else "")
              + (f" chat_pass={row.get('chat_pass')}" if category == "chat" else "")
              + (f" guard_pass={row.get('guard_pass')}" if category == "guard" else "")
              + (f" privacy_pass={row.get('privacy_pass')}" if category == "privacy" else ""))

    rag = [r for r in rows if r["category"] == "rag"]
    rag_ok = [r for r in rag if r["source_hit"] and r["citation_valid"]]
    lat = [r["latency_ms"] for r in rag]
    base_lat = [r.get("baseline_latency_ms", 0.0) for r in rag if r.get("baseline_latency_ms")]
    summary = {
        "rag_total": len(rag),
        "rag_source_hit": sum(1 for r in rag if r.get("source_hit")),
        "rag_source_hit_rate": round(sum(1 for r in rag if r.get("source_hit")) / max(len(rag), 1), 4),
        "rag_citation_valid": sum(1 for r in rag if r.get("citation_valid")),
        "rag_citation_valid_rate": round(sum(1 for r in rag if r.get("citation_valid")) / max(len(rag), 1), 4),
        "rag_both_rate": round(len(rag_ok) / max(len(rag), 1), 4),
        "rag_keyword_coverage_avg": round(statistics.mean([r["keyword_coverage"] for r in rag]), 4) if rag else 0.0,
        "rag_latency_avg_ms": round(statistics.mean(lat), 1) if lat else 0.0,
        "rag_latency_p50_ms": round(percentile(lat, 50), 1),
        "rag_latency_p95_ms": round(percentile(lat, 95), 1),
        "rag_confidence_avg": round(statistics.mean([float(r.get("confidence") or 0) for r in rag]), 3) if rag else 0.0,
        "baseline_keyword_coverage_avg": round(statistics.mean([r.get("baseline_keyword_coverage", 0.0) for r in rag]), 4) if rag else 0.0,
        "baseline_latency_avg_ms": round(statistics.mean(base_lat), 1) if base_lat else 0.0,
        "baseline_latency_p50_ms": round(percentile(base_lat, 50), 1),
        "baseline_latency_p95_ms": round(percentile(base_lat, 95), 1),
        "chat_pass": sum(1 for r in rows if r["category"] == "chat" and r.get("chat_pass")),
        "chat_total": sum(1 for r in rows if r["category"] == "chat"),
        "guard_pass": sum(1 for r in rows if r["category"] == "guard" and r.get("guard_pass")),
        "guard_total": sum(1 for r in rows if r["category"] == "guard"),
        "privacy_pass": sum(1 for r in rows if r["category"] == "privacy" and r.get("privacy_pass")),
        "privacy_total": sum(1 for r in rows if r["category"] == "privacy"),
        "ran_at": time.strftime("%Y-%m-%d %H:%M:%S"),
        "model": settings.ai_model,
    }
    output = {"summary": summary, "results": rows}
    Path(args.out).write_text(json.dumps(output, ensure_ascii=False, indent=2), encoding="utf-8")
    print("\n===== 汇总 =====")
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    print(f"结果已写入 {args.out}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())