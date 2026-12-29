"""Small stateless API for PowerSense Android. No access to legacy session DB."""
from flask import Flask, jsonify, request
from analytics import analyze

app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = 256 * 1024

@app.get("/health")
def health():
    return jsonify(status="ok", service="PowerSense Cloud", version="1")

@app.post("/api/v1/insights")
def insights():
    try:
        return jsonify(analyze(request.get_json(silent=True)))
    except (ValueError, TypeError) as exc:
        return jsonify(error=str(exc)), 400

@app.errorhandler(413)
def too_large(_):
    return jsonify(error="Request too large"), 413
