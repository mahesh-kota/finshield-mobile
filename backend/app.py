from fastapi import FastAPI
from pydantic import BaseModel
from typing import Optional, List, Tuple
from urllib.parse import urlparse, parse_qs, unquote
import os
import re

app = FastAPI(title="FinShield Mobile Guard API (MuRIL + Heuristic Fusion)")

MURIL_MODEL_PATH = os.getenv("FINSHIELD_MURIL_PATH", r"C:\Users\mahes\finshield-project\models\muril_finshield_final")
_tokenizer = None
_model = None
_muril_status = "UNINITIALIZED"

def get_muril_classifier():
    global _tokenizer, _model, _muril_status
    if _muril_status != "UNINITIALIZED":
        return _tokenizer, _model
    try:
        import torch
        from transformers import AutoTokenizer, AutoModelForSequenceClassification

        source = MURIL_MODEL_PATH if os.path.isdir(MURIL_MODEL_PATH) else "google/muril-base-cased"
        _tokenizer = AutoTokenizer.from_pretrained(source)
        _model = AutoModelForSequenceClassification.from_pretrained(source)
        _model.eval()
        _muril_status = f"LOADED:{source}"
    except Exception as exc:
        _muril_status = f"FALLBACK_RULES_ONLY:{exc}"
        _tokenizer, _model = None, None
    return _tokenizer, _model

def score_with_muril(text: str) -> Tuple[Optional[int], str]:
    tokenizer, model = get_muril_classifier()
    if tokenizer is None or model is None:
        return None, _muril_status
    import torch
    inputs = tokenizer(text, return_tensors="pt", truncation=True, max_length=256)
    with torch.no_grad():
        logits = model(**inputs).logits
        probs = torch.softmax(logits, dim=-1).squeeze().tolist()
    # Assumes label 1 = fraudulent / manipulative financial text
    scam_prob = probs[1] if isinstance(probs, list) and len(probs) > 1 else float(probs)
    return int(round(scam_prob * 100)), _muril_status

class UPIVerifyReq(BaseModel):
    qr_payload: str
    displayed_merchant_name: Optional[str] = None

class TextAnalyzeReq(BaseModel):
    extracted_text: str
    source_app: str = "WhatsApp"

class RiskFusionReq(BaseModel):
    upi_risk_score: int
    text_risk_score: int
    amount_inr: float
    is_on_active_call: bool
    is_late_night: bool
    is_new_payee: bool = True

@app.get("/health")
def health():
    _, _ = get_muril_classifier()
    return {"status": "ok", "muril_engine": _muril_status}

@app.post("/api/v1/verify-upi")
def verify_upi(req: UPIVerifyReq):
    flags: List[str] = []
    score = 10

    parsed = urlparse(req.qr_payload.strip())
    params = parse_qs(parsed.query)
    vpa = params.get("pa", [""])[0].lower()
    qr_name = unquote(params.get("pn", [""])[0]).strip()
    mode = params.get("mode", [""])[0]

    if parsed.scheme != "upi" or not vpa:
        flags.append("Malformed or non-standard UPI URI")
        score += 40

    if mode in {"02", "04"} or "collect" in req.qr_payload.lower():
        flags.append("Collect/Intent request detected (money leaves your account)")
        score += 35

    suspicious_handles = ("quickpay", "prize", "refund", "kyc", "lottery", "reward", "helpdesk", "care")
    if any(k in vpa for k in suspicious_handles):
        flags.append(f"High-risk VPA handle pattern: {vpa}")
        score += 35

    if req.displayed_merchant_name and qr_name:
        if req.displayed_merchant_name.strip().lower() != qr_name.lower():
            flags.append(f"Sticker mismatch: '{req.displayed_merchant_name}' vs QR '{qr_name}'")
            score += 40

    if re.search(r"\d{2,}@", vpa):
        flags.append("Numeric-heavy personal VPA masquerading as an organization")
        score += 20

    score = min(score, 100)
    verdict = "HIGH RISK" if score >= 65 else ("CAUTION" if score >= 35 else "SAFE")
    return {"risk_score": score, "verdict": verdict, "flags": flags or ["Valid UPI QR structure"]}

@app.post("/api/v1/analyze-text")
def analyze_text(req: TextAnalyzeReq):
    text = req.extracted_text.lower()
    red_flags: List[str] = []
    rule_score = 5

    # English + Hinglish + Telugu-transliterated financial scam patterns
    multilingual_rules = [
        (r"guaranteed\s+return|100%\s+profit|double\s+your\s+money|daily\s+profit|pakka\s+profit|dabbulu\s+double|confirm\s+return",
         "Unrealistic guaranteed return promise (EN/HI/TE)", 40),
        (r"sebi\s+registered|vip\s+trading|block\s+deal|ipo\s+allotment|insider\s+tip|operator\s+call",
         "Fake SEBI / institutional insider trading lure", 30),
        (r"kyc\s+update|account\s+blocked|suspend|electricity\s+disconnect|apk\s+install|khata\s+band",
         "Account-suspension or urgent KYC threat", 35),
        (r"upi|pay\s+now|registration\s+fee|processing\s+fee|tax\s+clearance|advance\s+pay|dabbulu\s+pampandi",
         "Advance-fee payment demand", 25),
    ]
    for pattern, label, weight in multilingual_rules:
        if re.search(pattern, text):
            red_flags.append(label)
            rule_score += weight

    rule_score = min(rule_score, 100)
    muril_score, engine_info = score_with_muril(req.extracted_text)

    if muril_score is not None:
        # Fuse MuRIL neural probability (60%) + domain rule engine (40%), preserving strong rule hits
        fused_score = max(rule_score, int(round(0.60 * muril_score + 0.40 * rule_score)))
        red_flags.insert(0, f"MuRIL Multilingual NLP Scam Score: {muril_score}/100")
    else:
        fused_score = rule_score

    fused_score = min(fused_score, 100)
    verdict = "HIGH RISK" if fused_score >= 60 else ("CAUTION" if fused_score >= 30 else "SAFE")
    return {
        "risk_score": fused_score,
        "verdict": verdict,
        "red_flags": red_flags or ["No high-risk scam patterns found"],
        "engine": engine_info
    }

@app.post("/api/v1/risk-fusion")
def risk_fusion(req: RiskFusionReq):
    reasons: List[str] = []
    final_score = max(req.upi_risk_score, req.text_risk_score)

    if req.is_on_active_call:
        reasons.append("Active phone/VoIP call during payment (high social-engineering risk)")
        final_score += 25
    if req.is_late_night:
        reasons.append("Late-night transaction window (11 PM - 5 AM)")
        final_score += 15
    if req.is_new_payee and req.amount_inr >= 2000:
        reasons.append(f"High-value transfer (INR {req.amount_inr:,.0f}) to unverified/new VPA")
        final_score += 15

    final_score = min(final_score, 100)
    verdict = "HIGH RISK" if final_score >= 65 else ("CAUTION" if final_score >= 35 else "SAFE")
    cooling_off = 15 if final_score >= 65 else (5 if final_score >= 35 else 0)

    return {
        "final_risk_score": final_score,
        "verdict": verdict,
        "context_reasons": reasons,
        "trigger_cooling_off_seconds": cooling_off
    }