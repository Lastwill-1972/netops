# -*- coding: utf-8 -*-
"""bench-api.py — 后端核心接口性能基准（任务书「系统性能」验证）。

用法（任意目录，建议在 netops 下）：
    .\\opsllm\\.venv\\Scripts\\python.exe .\\scripts\\bench-api.py
    .\\opsllm\\.venv\\Scripts\\python.exe .\\scripts\\bench-api.py --out .\\scripts\\bench-result.json

说明：
  - 先用验证码 + Redis 取答案登录 admin 拿 JWT；
  - 每个接口先预热 2 次，再采样 N 次（默认 30，AI 摘要接口默认 3 次），统计平均/P50/P95/最小/最大毫秒；
  - 不清理缓存，测的是日常热态响应；AI 摘要接口受模型网络波动影响，仅作量级参考。
"""
import argparse
import json
import os
import shutil
import statistics
import subprocess
import time
import urllib.request
from datetime import datetime
from pathlib import Path

BASE = os.environ.get("NETOPS_BASE", "http://127.0.0.1:8080")


def redis_cli_path():
    path = os.environ.get("REDIS_CLI") or shutil.which("redis-cli")
    if not path and os.name == "nt":
        default = Path("D:/redis/redis-cli.exe")
        if default.exists():
            path = str(default)
    return path


def http_json(method: str, path: str, token: str = "", body=None, timeout: int = 60):
    data = None
    headers = {}
    if token:
        headers["Authorization"] = "Bearer " + token
    if body is not None:
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
        headers["Content-Type"] = "application/json"
    req = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8"))


def login() -> str:
    captcha = http_json("GET", "/api/captcha")["data"]
    key = captcha["captchaKey"]
    cli = redis_cli_path()
    code = ""
    if cli:
        out = subprocess.run([cli, "GET", "netops:captcha:" + key], capture_output=True, text=True, timeout=5)
        code = out.stdout.strip().strip('"')
    if not code:
        raise SystemExit("无法从 Redis 读取验证码答案，请确认 Redis 与 redis-cli 可用")
    resp = http_json("POST", "/api/auth/login", body={
        "username": "admin", "password": "123456", "captchaKey": key, "captchaCode": code,
    })
    token = (resp.get("data") or {}).get("token")
    if not token:
        raise SystemExit("登录失败：" + json.dumps(resp, ensure_ascii=False))
    return token


def pct(values, p):
    data = sorted(values)
    idx = min(len(data) - 1, max(0, int(round(p / 100.0 * (len(data) - 1)))))
    return data[idx]


def bench(name: str, fn, token: str, n: int, warmup: int = 2):
    for _ in range(warmup):
        fn(token)
    times = []
    for _ in range(n):
        t0 = time.perf_counter()
        fn(token)
        times.append(round((time.perf_counter() - t0) * 1000, 1))
    return {
        "name": name,
        "samples": n,
        "avgMs": round(statistics.mean(times), 1),
        "p50Ms": pct(times, 50),
        "p95Ms": pct(times, 95),
        "minMs": min(times),
        "maxMs": max(times),
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--samples", type=int, default=30)
    parser.add_argument("--out", default=str(Path(__file__).resolve().parent / "bench-result.json"))
    args = parser.parse_args()

    token = login()
    alarms = http_json("GET", "/api/alarms?page=1&size=10", token)["data"]["list"]
    alarm_id = alarms[0]["id"]

    cases = [
        ("告警分页 /api/alarms", lambda t: http_json("GET", "/api/alarms?page=1&size=10", t), args.samples),
        ("监测概览 /api/metrics/overview", lambda t: http_json("GET", "/api/metrics/overview?hours=24", t), args.samples),
        ("网络拓扑 /api/topology", lambda t: http_json("GET", "/api/topology", t), args.samples),
        ("业务通道 /api/channels", lambda t: http_json("GET", "/api/channels", t), args.samples),
        ("巡检计划 /api/inspections", lambda t: http_json("GET", "/api/inspections", t), args.samples),
        ("影响范围 /api/alarms/{id}/impact", lambda t: http_json("GET", f"/api/alarms/{alarm_id}/impact", t), args.samples),
        ("知识库列表 /api/kb/documents", lambda t: http_json("GET", "/api/kb/documents", t), 10),
        ("巡检摘要 /api/ai/inspection-summary", lambda t: http_json("POST", "/api/ai/inspection-summary?hours=24", t, body={}), 3),
    ]
    results = []
    for name, fn, n in cases:
        try:
            row = bench(name, fn, token, n)
            results.append(row)
            print(f"{name}: avg={row['avgMs']}ms p50={row['p50Ms']}ms p95={row['p95Ms']}ms (n={n})")
        except Exception as exc:  # noqa: BLE001
            print(f"{name}: 跳过（{exc}）")
            results.append({"name": name, "error": str(exc)})

    output = {
        "generatedAt": datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
        "baseUrl": BASE,
        "samples": args.samples,
        "results": results,
    }
    Path(args.out).write_text(json.dumps(output, ensure_ascii=False, indent=2), encoding="utf-8")
    print("结果已写入", args.out)


if __name__ == "__main__":
    main()