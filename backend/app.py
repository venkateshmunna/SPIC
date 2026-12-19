import traceback
import re
import datetime
import secrets
import ipaddress
import os
from contextlib import asynccontextmanager
from urllib.parse import urlparse
from fastapi import FastAPI, Depends, Header, HTTPException, Query, Request, Response, status
from fastapi.middleware.cors import CORSMiddleware
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel
from sqlalchemy import func, text
from sqlalchemy.orm import Session
from typing import Optional, Tuple
import json

from database import (
    AuthSession,
    DebateRecord,
    NotificationPreference,
    NotificationRecord,
    User,
    get_db,
    hash_session_token,
    init_db,
    is_legacy_password_hash,
    utc_now,
)
from debate_engine import DebateEngine, MODEL_CONFIG
from ollama_companion import OllamaCompanion, OllamaCompanionError
from otp_service import discard_otp, generate_otp, verify_otp, send_email_code
from notify_service import notify_debate_completion

ollama_companion = OllamaCompanion()


@asynccontextmanager
async def lifespan(_app):
    yield
    await ollama_companion.shutdown()


app = FastAPI(title="SYNAPSE API", version="2.2.0", lifespan=lifespan)

cors_allowed_origins = [
    origin.strip().rstrip("/")
    for origin in os.getenv(
        "SYNAPSE_CORS_ALLOWED_ORIGINS",
        "http://127.0.0.1:8000,http://localhost:8000",
    ).split(",")
    if origin.strip()
]

app.add_middleware(
    CORSMiddleware,
    allow_origins=cors_allowed_origins,
    allow_credentials=False,
    allow_methods=["*"],
    allow_headers=["*"],
)

init_db()

@app.get("/health", include_in_schema=False)
def health_check(db: Session = Depends(get_db)):
    db.execute(text("SELECT 1"))
    return {"status": "ok"}

# Serve full frontend directory
app.mount("/app", StaticFiles(directory="../frontend", html=True), name="frontend")

class RequestOTP(BaseModel):
    target: str

class VerifyOTPRequest(BaseModel):
    target: str
    code: str
    full_name: Optional[str] = "User"

class UserRegister(BaseModel):
    full_name: str
    email: str
    password: str

class UserLogin(BaseModel):
    email: str
    password: str

class ProfileUpdate(BaseModel):
    full_name: str

class DebateRequest(BaseModel):
    question: str
    mode: Optional[str] = "groq"
    debate_mode: Optional[str] = "standard"
    recipient: Optional[str] = None

class SaveDebateRequest(BaseModel):
    question: str
    mode: str
    r1: dict
    r2: dict
    scores: dict
    synthesis: str
    user_email: Optional[str] = None
    history_id: Optional[int] = None
    debate_mode: Optional[str] = "standard"
    winner: Optional[str] = None

class NotificationPreferencesRequest(BaseModel):
    email_enabled: bool
    email: Optional[str] = None


LOCAL_COMPANION_ORIGINS = {
    origin.strip().rstrip("/").lower()
    for origin in os.getenv(
        "SYNAPSE_OLLAMA_ALLOWED_ORIGINS",
        "http://127.0.0.1:8000,http://localhost:8000",
    ).split(",")
    if origin.strip()
}


class AuthContext:
    def __init__(self, user: User, session: AuthSession):
        self.user = user
        self.session = session


SESSION_LIFETIME_DAYS = 30


def _is_loopback_host(host: Optional[str]) -> bool:
    if not host:
        return False
    if host.lower() == "localhost":
        return True
    try:
        return ipaddress.ip_address(host).is_loopback
    except ValueError:
        return False


def _require_local_companion_request(request: Request, require_origin: bool = False) -> None:
    peer_host = request.client.host if request.client else None
    request_host = request.url.hostname
    origin = request.headers.get("origin")
    if not _is_loopback_host(peer_host) or not _is_loopback_host(request_host):
        raise HTTPException(status_code=403, detail="Ollama Local is available only through the laptop's loopback interface.")
    if require_origin and not origin:
        raise HTTPException(status_code=403, detail="Open SYNAPSE from a configured localhost origin, not file://.")
    if origin:
        parsed_origin = urlparse(origin)
        if (
            parsed_origin.scheme not in {"http", "https"}
            or not _is_loopback_host(parsed_origin.hostname)
            or origin.rstrip("/").lower() not in LOCAL_COMPANION_ORIGINS
        ):
            raise HTTPException(status_code=403, detail="Use a localhost origin listed in SYNAPSE_OLLAMA_ALLOWED_ORIGINS.")


def _create_auth_response(db: Session, user: User):
    token = secrets.token_urlsafe(32)
    expires_at = utc_now() + datetime.timedelta(days=SESSION_LIFETIME_DAYS)
    db.add(AuthSession(
        user_id=user.id,
        token_hash=hash_session_token(token),
        expires_at=expires_at,
    ))
    db.commit()
    return {
        "status": "success",
        "user": {"full_name": user.full_name, "email": user.email},
        "access_token": token,
        "token_type": "bearer",
        "expires_at": expires_at.isoformat() + "Z",
    }


def _resolve_auth_context(authorization: Optional[str], db: Session) -> AuthContext:
    scheme, separator, token = (authorization or "").partition(" ")
    if not separator or scheme.lower() != "bearer" or not token.strip():
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="A valid bearer session is required.",
            headers={"WWW-Authenticate": "Bearer"},
        )
    session = db.query(AuthSession).filter(
        AuthSession.token_hash == hash_session_token(token.strip())
    ).first()
    now = utc_now()
    if session is None or session.revoked_at is not None or session.expires_at <= now:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="The session is invalid or expired. Sign in again.",
            headers={"WWW-Authenticate": "Bearer"},
        )
    user = db.query(User).filter(User.id == session.user_id).first()
    if user is None:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="The account no longer exists.")
    return AuthContext(user, session)


def get_current_auth(
    authorization: Optional[str] = Header(default=None),
    db: Session = Depends(get_db),
) -> AuthContext:
    return _resolve_auth_context(authorization, db)


def get_optional_auth(
    authorization: Optional[str] = Header(default=None),
    db: Session = Depends(get_db),
) -> Optional[AuthContext]:
    if authorization is None:
        return None
    return _resolve_auth_context(authorization, db)


def _profile(user: User):
    return {"id": user.id, "full_name": user.full_name, "email": user.email}


def _debate_record(
    user_id: int,
    question: str,
    mode: str,
    debate_mode: str,
    round1: dict,
    round2: dict,
    scores: Optional[dict],
    synthesis: str,
    winner: Optional[str],
    is_saved: bool = False,
):
    return DebateRecord(
        user_id=user_id,
        question=question,
        engine_used=mode,
        debate_mode=debate_mode,
        round1_alpha=round1.get("alpha"),
        round1_beta=round1.get("beta"),
        round1_gamma=round1.get("gamma"),
        round2_alpha=round2.get("alpha"),
        round2_beta=round2.get("beta"),
        round2_gamma=round2.get("gamma"),
        scores_json=json.dumps(scores or {}),
        synthesis=synthesis,
        winner=winner,
        is_saved=1 if is_saved else 0,
    )


def _serialize_debate(record: DebateRecord):
    try:
        scores = json.loads(record.scores_json or "{}")
    except json.JSONDecodeError as error:
        raise HTTPException(status_code=500, detail="A stored debate score record is invalid.") from error
    return {
        "id": record.id,
        "question": record.question,
        "mode": record.engine_used,
        "debate_mode": record.debate_mode or "standard",
        "round1": {
            "alpha": record.round1_alpha,
            "beta": record.round1_beta,
            "gamma": record.round1_gamma,
        },
        "round2": {
            "alpha": record.round2_alpha,
            "beta": record.round2_beta,
            "gamma": record.round2_gamma,
        },
        "scores": scores,
        "synthesis": record.synthesis,
        "winner": record.winner,
        "is_saved": bool(record.is_saved),
        "created_at": record.created_at.isoformat() + "Z" if record.created_at else None,
    }


def _list_user_debates(
    db: Session,
    user_id: int,
    saved: Optional[bool],
    limit: int,
    offset: int,
):
    query = db.query(DebateRecord).filter(DebateRecord.user_id == user_id)
    if saved is not None:
        query = query.filter(DebateRecord.is_saved == (1 if saved else 0))
    total = query.count()
    records = query.order_by(DebateRecord.created_at.desc(), DebateRecord.id.desc()) \
        .offset(offset).limit(limit).all()
    return {
        "items": [_serialize_debate(record) for record in records],
        "total": total,
        "limit": limit,
        "offset": offset,
    }

@app.post("/api/auth/request-otp")
def request_otp_endpoint(req: RequestOTP):
    target = req.target.strip().lower()
    if not re.fullmatch(r"[^@\s]+@[^@\s]+\.[^@\s]+", target):
        raise HTTPException(status_code=400, detail="Enter a valid email address.")

    code = generate_otp(target)
    success = send_email_code(target, code)

    if not success:
        discard_otp(target)
        raise HTTPException(status_code=502, detail="Failed to send verification code.")
    return {"status": "success", "message": f"Verification code sent to {target}"}

@app.post("/api/auth/verify-otp")
def verify_otp_endpoint(req: VerifyOTPRequest, db: Session = Depends(get_db)):
    target = req.target.strip().lower()
    if not re.fullmatch(r"[^@\s]+@[^@\s]+\.[^@\s]+", target):
        raise HTTPException(status_code=400, detail="Enter a valid email address.")
    if not verify_otp(target, req.code):
        raise HTTPException(status_code=400, detail="Invalid or expired verification code.")

    user = db.query(User).filter(User.email == target).first()
    if not user:
        user = User(
            full_name=(req.full_name or "").strip() or target.split("@")[0],
            email=target,
            hashed_password="OTP_VERIFIED_USER"
        )
        db.add(user)
        db.commit()
        db.refresh(user)

    return _create_auth_response(db, user)

@app.post("/api/auth/register")
def register(user_data: UserRegister, db: Session = Depends(get_db)):
    email = user_data.email.strip().lower()
    full_name = user_data.full_name.strip()
    if not full_name or not user_data.password:
        raise HTTPException(status_code=400, detail="A name and password are required.")
    existing = db.query(User).filter(User.email == email).first()
    if existing:
        raise HTTPException(status_code=400, detail="An account with this email already exists.")
    
    new_user = User(
        full_name=full_name,
        email=email,
        hashed_password=User.hash_password(user_data.password)
    )
    db.add(new_user)
    db.commit()
    db.refresh(new_user)
    return _create_auth_response(db, new_user)

@app.post("/api/auth/login")
def login(credentials: UserLogin, db: Session = Depends(get_db)):
    email = credentials.email.strip().lower()
    user = db.query(User).filter(User.email == email).first()
    if not user or not user.verify_password(credentials.password):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid credentials. Verify your email and password."
        )
    if is_legacy_password_hash(user.hashed_password):
        user.hashed_password = User.hash_password(credentials.password)
        db.commit()
    return _create_auth_response(db, user)

@app.get("/api/auth/me")
def get_profile(auth: AuthContext = Depends(get_current_auth)):
    return {"status": "success", "user": _profile(auth.user)}

@app.patch("/api/auth/me")
def update_profile(
    req: ProfileUpdate,
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    full_name = req.full_name.strip()
    if not full_name:
        raise HTTPException(status_code=400, detail="A profile name cannot be empty.")
    auth.user.full_name = full_name
    db.commit()
    return {"status": "success", "user": _profile(auth.user)}

@app.post("/api/auth/logout")
def logout(
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    auth.session.revoked_at = utc_now()
    db.commit()
    return {"status": "success"}


@app.post("/api/ollama/pair")
async def ollama_pair(request: Request, response: Response):
    _require_local_companion_request(request, require_origin=True)
    if not ollama_companion.enabled:
        raise HTTPException(status_code=503, detail="Ollama Local is disabled on this backend.")
    response.headers["Cache-Control"] = "no-store"
    try:
        token = ollama_companion.pair()
    except OllamaCompanionError as error:
        raise HTTPException(status_code=503, detail=str(error))
    return {"token": token, "expires_in": 600}


@app.get("/api/ollama/status")
async def ollama_status(
    request: Request,
    response: Response,
    companion_token: Optional[str] = Header(default=None, alias="X-Synapse-Companion-Token"),
):
    _require_local_companion_request(request)
    if not ollama_companion.is_authorized(companion_token):
        raise HTTPException(status_code=401, detail="Pair with the local companion before checking Ollama status.")
    response.headers["Cache-Control"] = "no-store"
    return await ollama_companion.status()


@app.post("/api/debate/run")
async def run_debate(
    req: DebateRequest,
    request: Request,
    db: Session = Depends(get_db),
    auth: Optional[AuthContext] = Depends(get_optional_auth),
):
    if not req.question.strip():
        raise HTTPException(status_code=400, detail="Motion/question cannot be empty.")
    if str(req.mode or "").lower() == "ollama":
        _require_local_companion_request(request)
        if not ollama_companion.is_authorized(request.headers.get("x-synapse-companion-token")):
            raise HTTPException(status_code=401, detail="Pair with the local companion before starting Ollama inference.")
    
    try:
        engine = DebateEngine(mode=req.mode, debate_mode=req.debate_mode)
        if engine.mode == "ollama":
            async with ollama_companion.local_inference(request.headers.get("x-synapse-companion-token")):
                r1 = await engine.run_round_1(req.question)
                r2 = await engine.run_round_2(req.question, r1)
                evaluation = await engine.run_judge_evaluation(req.question, r1, r2)
        else:
            r1 = await engine.run_round_1(req.question)
            r2 = await engine.run_round_2(req.question, r1)
            evaluation = await engine.run_judge_evaluation(req.question, r1, r2)
        history_id = None
        notification_record = None
        if auth is not None:
            record = _debate_record(
                user_id=auth.user.id,
                question=req.question,
                mode=engine.mode,
                debate_mode=engine.debate_mode,
                round1=r1,
                round2=r2,
                scores=evaluation.get("scores"),
                synthesis=evaluation.get("synthesis", ""),
                winner=evaluation.get("winner"),
            )
            db.add(record)
            db.flush()
            notification_record = NotificationRecord(
                user_id=auth.user.id,
                debate_id=record.id,
                title="Debate complete",
                body=evaluation.get("synthesis", ""),
            )
            db.add(notification_record)
            db.commit()
            history_id = record.id

        preferences = None
        if auth is not None:
            preferences = db.query(NotificationPreference).filter(
                NotificationPreference.user_id == auth.user.id
            ).first()
        recipient = (req.recipient or "").strip() if engine.mode == "groq" else ""
        if engine.mode == "groq" and not recipient and preferences and preferences.email_enabled:
            recipient = preferences.email or ""
        email_status = "not_requested"
        if recipient:
            email_status = "sent" if notify_debate_completion(
                recipient,
                req.question,
                evaluation.get("synthesis", "")
            ) else "failed"
        if notification_record is not None:
            notification_record.email_status = email_status
            db.commit()
        return {
            "status": "success",
            "mode": engine.mode,
            "debate_mode": engine.debate_mode,
            "round1": r1,
            "round2": r2,
            "evaluation": evaluation,
            "history_id": history_id,
            "email_notification_status": email_status,
        }
    except OllamaCompanionError as e:
        raise HTTPException(status_code=503, detail=str(e))
    except HTTPException:
        raise
    except Exception as e:
        traceback.print_exc()
        raise HTTPException(status_code=500, detail=str(e))

@app.post("/api/debate/save")
def save_debate(
    req: SaveDebateRequest,
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    try:
        if req.history_id is not None:
            rec = db.query(DebateRecord).filter(
                DebateRecord.id == req.history_id,
                DebateRecord.user_id == auth.user.id,
            ).first()
            if rec is None:
                raise HTTPException(status_code=404, detail="Debate not found for this account.")
            rec.is_saved = 1
        else:
            if not req.question.strip():
                raise HTTPException(status_code=400, detail="A question is required to save a debate.")
            rec = _debate_record(
                user_id=auth.user.id,
                question=req.question,
                mode=req.mode,
                debate_mode=req.debate_mode or "standard",
                round1=req.r1,
                round2=req.r2,
                scores=req.scores,
                synthesis=req.synthesis,
                winner=req.winner,
                is_saved=True,
            )
            db.add(rec)
        db.commit()
        return {"status": "success", "id": rec.id, "debate": _serialize_debate(rec)}
    except HTTPException:
        raise
    except Exception as e:
        raise HTTPException(status_code=500, detail=str(e))

@app.get("/api/debate/history")
def debate_history(
    saved: Optional[bool] = None,
    limit: int = Query(default=50, ge=1, le=100),
    offset: int = Query(default=0, ge=0),
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    return _list_user_debates(db, auth.user.id, saved, limit, offset)

@app.get("/api/debate/saved")
def saved_debates(
    limit: int = Query(default=50, ge=1, le=100),
    offset: int = Query(default=0, ge=0),
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    return _list_user_debates(db, auth.user.id, True, limit, offset)

@app.delete("/api/debate/saved/{debate_id}")
def unsave_debate(
    debate_id: int,
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    record = db.query(DebateRecord).filter(
        DebateRecord.id == debate_id,
        DebateRecord.user_id == auth.user.id,
        DebateRecord.is_saved == 1,
    ).first()
    if record is None:
        raise HTTPException(status_code=404, detail="Saved debate not found.")
    record.is_saved = 0
    db.commit()
    return {"status": "success"}

@app.get("/api/models")
def model_catalogue():
    return {
        "engines": [
            {
                "mode": mode,
                "provider": "Groq" if mode == "groq" else "Ollama",
                "models": [
                    {"agent": agent, "model": model}
                    for agent, model in models.items()
                ],
            }
            for mode, models in MODEL_CONFIG.items()
        ]
    }

@app.get("/api/analytics")
def debate_analytics(
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    user_records = db.query(DebateRecord).filter(DebateRecord.user_id == auth.user.id)
    total = user_records.count()
    saved = user_records.filter(DebateRecord.is_saved == 1).count()
    by_engine = db.query(
        DebateRecord.engine_used,
        func.count(DebateRecord.id),
    ).filter(
        DebateRecord.user_id == auth.user.id,
    ).group_by(DebateRecord.engine_used).all()
    return {
        "total_debates": total,
        "saved_debates": saved,
        "by_engine": {mode: count for mode, count in by_engine},
    }

@app.get("/api/notifications/preferences")
def get_notification_preferences(
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    preference = db.query(NotificationPreference).filter(
        NotificationPreference.user_id == auth.user.id
    ).first()
    return {
        "email_enabled": preference.email_enabled if preference else False,
        "email": preference.email if preference else None,
    }

@app.put("/api/notifications/preferences")
def update_notification_preferences(
    req: NotificationPreferencesRequest,
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    email = (req.email or "").strip().lower() or None
    if req.email_enabled and (email is None or not re.fullmatch(r"[^@\s]+@[^@\s]+\.[^@\s]+", email)):
        raise HTTPException(status_code=400, detail="A valid email is required to enable notifications.")
    preference = db.query(NotificationPreference).filter(
        NotificationPreference.user_id == auth.user.id
    ).first()
    if preference is None:
        preference = NotificationPreference(user_id=auth.user.id)
        db.add(preference)
    preference.email_enabled = req.email_enabled
    preference.email = email
    db.commit()
    return {"email_enabled": preference.email_enabled, "email": preference.email}

@app.get("/api/notifications")
def list_notifications(
    limit: int = Query(default=50, ge=1, le=100),
    offset: int = Query(default=0, ge=0),
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    query = db.query(NotificationRecord).filter(NotificationRecord.user_id == auth.user.id)
    total = query.count()
    unread_count = query.filter(NotificationRecord.is_read.is_(False)).count()
    records = query.order_by(NotificationRecord.created_at.desc(), NotificationRecord.id.desc()) \
        .offset(offset).limit(limit).all()
    return {
        "items": [
            {
                "id": record.id,
                "debate_id": record.debate_id,
                "title": record.title,
                "body": record.body,
                "email_status": record.email_status,
                "is_read": record.is_read,
                "created_at": record.created_at.isoformat() + "Z",
            }
            for record in records
        ],
        "total": total,
        "unread_count": unread_count,
        "limit": limit,
        "offset": offset,
    }

@app.patch("/api/notifications/{notification_id}/read")
def mark_notification_read(
    notification_id: int,
    auth: AuthContext = Depends(get_current_auth),
    db: Session = Depends(get_db),
):
    record = db.query(NotificationRecord).filter(
        NotificationRecord.id == notification_id,
        NotificationRecord.user_id == auth.user.id,
    ).first()
    if record is None:
        raise HTTPException(status_code=404, detail="Notification not found.")
    record.is_read = True
    db.commit()
    return {"status": "success"}

if __name__ == "__main__":
    import uvicorn
    uvicorn.run("app:app", host="127.0.0.1", port=8000, reload=True)