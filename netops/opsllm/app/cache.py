import hashlib
import json
import socket
import time
from typing import Any, Optional

from .config import settings


class RedisCache:
    """够用就好的 RESP 客户端：只实现 GET/SETEX/DEL/PING，连不上就当没有缓存。

    引一个 redis 包要动 requirements 和 venv；这里几十行 socket 就够，
    而且天然满足「Redis 挂了问答还能用」。
    """

    def __init__(self, host: str, port: int, db: int = 0, timeout: float = 0.4) -> None:
        self.host = host
        self.port = port
        self.db = db
        self.timeout = timeout
        self._down_until = 0.0

    def _cmd(self, *args: str) -> Optional[str]:
        if time.time() < self._down_until:
            return None
        try:
            with socket.create_connection((self.host, self.port), timeout=self.timeout) as sock:
                sock.settimeout(self.timeout)
                payload = ["*%d\r\n" % len(args)]
                for arg in args:
                    data = arg.encode("utf-8")
                    payload.append("$%d\r\n%s\r\n" % (len(data), arg))
                sock.sendall("".join(payload).encode("utf-8"))
                # 必须共用一个 buffered reader：两个 makefile 会让第二个读不到已缓冲的字节
                reader = sock.makefile("rb")
                head = reader.readline().decode("utf-8", "replace").strip()
                if not head or head.startswith("-"):
                    return None
                if head.startswith("$"):
                    size = int(head[1:])
                    if size < 0:
                        return None
                    body = reader.read(size + 2)
                    return body[:size].decode("utf-8", "replace")
                return head[1:]
        except OSError:
            self._down_until = time.time() + 5.0
            return None

    def get_json(self, key: str) -> Optional[Any]:
        raw = self._cmd("GET", key)
        if raw is None:
            return None
        try:
            return json.loads(raw)
        except ValueError:
            return None

    def set_json(self, key: str, value: Any, ttl: int) -> None:
        self._cmd("SETEX", key, str(ttl), json.dumps(value, ensure_ascii=False))

    def delete(self, key: str) -> None:
        self._cmd("DEL", key)

    def clear_prefix(self, pattern: str) -> None:
        """清指定前缀的缓存；用 Lua 一步完成 KEYS+DEL，避免逐键往返。"""
        script = (
            "local ks=redis.call('KEYS',ARGV[1]); "
            "if #ks==0 then return 0 end; "
            "for i=1,#ks,500 do "
            "redis.call('DEL',unpack(ks,i,math.min(i+499,#ks))) end; "
            "return #ks"
        )
        self._cmd("EVAL", script, "0", pattern)

    def ping(self) -> bool:
        return self._cmd("PING") == "PONG"


cache = RedisCache(settings.redis_host, settings.redis_port, settings.redis_db)


def key_for(namespace: str, payload: Any) -> str:
    raw = json.dumps(payload, ensure_ascii=False, sort_keys=True, default=str)
    digest = hashlib.sha256(raw.encode("utf-8")).hexdigest()[:24]
    return "netops:llm:%s:%s" % (namespace, digest)
