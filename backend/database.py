import datetime
import base64
import hashlib
import hmac
import os
import secrets
from dotenv import load_dotenv
from sqlalchemy import Boolean, create_engine, Column, Integer, String, Text, DateTime, ForeignKey, inspect, text
from sqlalchemy.engine import URL, make_url
from sqlalchemy.orm import declarative_base, sessionmaker, relationship

load_dotenv()


def build_database_url(database_url: str) -> URL:
    url = make_url(database_url)
    if url.get_backend_name() in {"postgres", "postgresql"}:
        query = dict(url.query)
        query.setdefault("sslmode", "require")
        url = url.set(drivername="postgresql+psycopg", query=query)
    return url


DATABASE_URL = build_database_url(os.getenv("DATABASE_URL", "sqlite:///./synapse.db"))
engine_options = {"pool_pre_ping": True}
if DATABASE_URL.get_backend_name() == "sqlite":
    engine_options["connect_args"] = {"check_same_thread": False}

engine = create_engine(DATABASE_URL, **engine_options)
SessionLocal = sessionmaker(autocommit=False, autoflush=False, bind=engine)
Base = declarative_base()


def utc_now():
    return datetime.datetime.now(datetime.timezone.utc).replace(tzinfo=None)


PASSWORD_SCHEME = "pbkdf2_sha256"
PASSWORD_ITERATIONS = 310_000


def hash_password_salt(password: str) -> str:
    salt = secrets.token_bytes(16)
    hashed = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, PASSWORD_ITERATIONS)
    return "$".join((
        PASSWORD_SCHEME,
        str(PASSWORD_ITERATIONS),
        base64.urlsafe_b64encode(salt).decode("ascii"),
        base64.urlsafe_b64encode(hashed).decode("ascii"),
    ))

def verify_password_salt(password: str, stored_hash: str) -> bool:
    try:
        scheme, iterations, encoded_salt, encoded_hash = stored_hash.split("$")
        if scheme != PASSWORD_SCHEME:
            return False
        iterations = int(iterations)
        if iterations < 100_000 or iterations > 1_000_000:
            return False
        salt = base64.urlsafe_b64decode(encoded_salt.encode("ascii"))
        expected = base64.urlsafe_b64decode(encoded_hash.encode("ascii"))
        check = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, iterations)
        return hmac.compare_digest(expected, check)
    except (ValueError, TypeError, UnicodeError):
        try:
            salt, expected = stored_hash.split(":")
            check = hashlib.sha256((salt + password).encode("utf-8")).hexdigest()
            return hmac.compare_digest(expected, check)
        except (ValueError, TypeError, UnicodeError):
            return False


def is_legacy_password_hash(stored_hash: str) -> bool:
    return ":" in stored_hash and not stored_hash.startswith(f"{PASSWORD_SCHEME}$")


def hash_session_token(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()

class User(Base):
    __tablename__ = "users"

    id = Column(Integer, primary_key=True, index=True)
    full_name = Column(String(100), nullable=False)
    email = Column(String(120), unique=True, index=True, nullable=False)
    hashed_password = Column(String(200), nullable=False)
    created_at = Column(DateTime, default=utc_now)

    debates = relationship("DebateRecord", back_populates="owner")
    sessions = relationship("AuthSession", back_populates="owner")
    notification_preferences = relationship("NotificationPreference", back_populates="owner", uselist=False)
    notifications = relationship("NotificationRecord", back_populates="owner")

    def verify_password(self, password: str) -> bool:
        return verify_password_salt(password, self.hashed_password)

    @staticmethod
    def hash_password(password: str) -> str:
        return hash_password_salt(password)

class DebateRecord(Base):
    __tablename__ = "debates"

    id = Column(Integer, primary_key=True, index=True)
    user_id = Column(Integer, ForeignKey("users.id"), nullable=True)
    question = Column(Text, nullable=False)
    engine_used = Column(String(20), default="groq")
    round1_alpha = Column(Text)
    round1_beta = Column(Text)
    round1_gamma = Column(Text)
    round2_alpha = Column(Text)
    round2_beta = Column(Text)
    round2_gamma = Column(Text)
    scores_json = Column(Text)
    synthesis = Column(Text)
    winner = Column(String(80), nullable=True)
    debate_mode = Column(String(20), default="standard", nullable=True)
    is_saved = Column(Integer, default=0)
    created_at = Column(DateTime, default=utc_now)

    owner = relationship("User", back_populates="debates")


class AuthSession(Base):
    __tablename__ = "auth_sessions"

    id = Column(Integer, primary_key=True, index=True)
    user_id = Column(Integer, ForeignKey("users.id"), nullable=False, index=True)
    token_hash = Column(String(64), unique=True, nullable=False, index=True)
    expires_at = Column(DateTime, nullable=False, index=True)
    revoked_at = Column(DateTime, nullable=True)
    created_at = Column(DateTime, default=utc_now, nullable=False)

    owner = relationship("User", back_populates="sessions")


class NotificationPreference(Base):
    __tablename__ = "notification_preferences"

    user_id = Column(Integer, ForeignKey("users.id"), primary_key=True)
    email_enabled = Column(Boolean, default=False, nullable=False)
    email = Column(String(320), nullable=True)
    updated_at = Column(DateTime, default=utc_now, onupdate=utc_now, nullable=False)

    owner = relationship("User", back_populates="notification_preferences")


class NotificationRecord(Base):
    __tablename__ = "notifications"

    id = Column(Integer, primary_key=True, index=True)
    user_id = Column(Integer, ForeignKey("users.id"), nullable=False, index=True)
    debate_id = Column(Integer, ForeignKey("debates.id"), nullable=True, index=True)
    title = Column(String(160), nullable=False)
    body = Column(Text, nullable=False)
    email_status = Column(String(20), default="not_requested", nullable=False)
    is_read = Column(Boolean, default=False, nullable=False)
    created_at = Column(DateTime, default=utc_now, nullable=False, index=True)

    owner = relationship("User", back_populates="notifications")
    debate = relationship("DebateRecord")

def init_db():
    Base.metadata.create_all(bind=engine)
    debate_columns = {column["name"] for column in inspect(engine).get_columns("debates")}
    with engine.begin() as connection:
        if "winner" not in debate_columns:
            connection.execute(text("ALTER TABLE debates ADD COLUMN winner VARCHAR(80)"))
        if "debate_mode" not in debate_columns:
            connection.execute(text("ALTER TABLE debates ADD COLUMN debate_mode VARCHAR(20)"))

def get_db():
    db = SessionLocal()
    try:
        yield db
    finally:
        db.close()