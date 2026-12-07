from pathlib import Path

from pydantic_settings import BaseSettings, SettingsConfigDict

ROOT = Path(__file__).resolve().parent.parent


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=ROOT / ".env", env_file_encoding="utf-8", extra="ignore")

    ai_base_url: str = "https://api.deepseek.com/v1"
    ai_api_key: str = ""
    ai_model: str = "deepseek-chat"
    ai_temperature: float = 0.2
    ai_timeout: int = 60
    top_k: int = 4
    min_score: float = 3.0

    redis_host: str = "127.0.0.1"
    redis_port: int = 6379
    redis_db: int = 0
    cache_ttl: int = 3600

    @property
    def llm_enabled(self) -> bool:
        return bool(self.ai_api_key.strip())

    @property
    def data_dir(self) -> Path:
        return ROOT / "data" / "regulations"


settings = Settings()