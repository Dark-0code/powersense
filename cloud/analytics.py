"""PowerSense cloud analytics. Inputs are RMS current readings, not voltage."""
from __future__ import annotations
import math
import statistics


def number(value, low, high, label):
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise ValueError(f"{label} must be a number")
    value = float(value)
    if not math.isfinite(value) or not low <= value <= high:
        raise ValueError(f"{label} outside valid range")
    return value


def predicted_level(values):
    """Single exponential smoothing with a data-driven smoothing parameter."""
    if len(values) < 10:
        return None
    # Select alpha on a rolling one-step validation error, not on future data.
    choices = (0.1, .25, .5, .75)
    scored = []
    for alpha in choices:
        level = values[0]
        errors = []
        for actual in values[1:]:
            errors.append(abs(actual - level))
            level += alpha * (actual - level)
        scored.append((statistics.mean(errors), alpha, level))
    error, alpha, level = min(scored)
    return {"amps": round(max(0, level), 3), "mae_amps": round(error, 3),
            "alpha": alpha, "method": "Exponential smoothing"}


def analyze(payload):
    if not isinstance(payload, dict):
        raise ValueError("JSON object required")
    voltage = number(payload.get("voltage", 230), 100, 260, "nominal voltage")
    pf = number(payload.get("power_factor", 1), .1, 1, "power factor")
    tariff = number(payload.get("tariff", 0), 0, 100000, "tariff")
    recent = payload.get("recent", [])
    if not isinstance(recent, list) or len(recent) > 600:
        raise ValueError("recent must contain at most 600 entries")
    # Recent points must be chronological, with timestamps in ms.
    points = []
    last_t = -1
    for x in recent:
        if not isinstance(x, dict):
            raise ValueError("invalid reading")
        t = int(number(x.get("t"), 0, 9e12, "reading time"))
        a = number(x.get("a"), 0, 100, "RMS amps")
        if t <= last_t: raise ValueError("timestamps must strictly increase")
        points.append((t, a))
        last_t = t
    # Current forecast uses only the newest contiguous run (gaps >5 s split the run).
    run = []
    for i, (t,a) in enumerate(points):
        if i and t-points[i-1][0] > 5000: run=[]
        run.append((t,a))
    duration = (run[-1][0]-run[0][0])/1000 if len(run)>1 else 0
    values = [a for _, a in run]
    forecast = predicted_level(values) if duration >= 10 else None
    if forecast:
        forecast["estimated_next_hour_kwh"] = round(forecast["amps"] * voltage * pf / 1000, 4)
        forecast["estimated_next_hour_cost"] = round(forecast["estimated_next_hour_kwh"] * tariff, 2) if tariff else None
        forecast["note"] = "Conditional estimate if the recent load continues; not a measured or guaranteed future bill."
        forecast["sample_seconds"] = round(duration,1)
    bins=payload.get("hourly", [])
    if not isinstance(bins,list) or len(bins)>168: raise ValueError("hourly must have at most 168 rows")
    hours=[]
    seen=set()
    for row in bins:
        if not isinstance(row,dict): raise ValueError("invalid hourly row")
        t=int(number(row.get("t"),0,9e12,"hour bucket"))
        if t in seen: raise ValueError("duplicate hour")
        seen.add(t)
        coverage=number(row.get("seconds"),0,3600,"hour coverage")
        kwh=number(row.get("kwh"),0,50,"estimated kWh")
        hours.append((t,coverage,kwh))
    # Daily forecast only from sufficiently monitored recent 24-hour window.
    hours.sort()
    latest=hours[-1][0] if hours else 0
    window=[x for x in hours if latest-23*3600000<=x[0]<=latest]
    coverage=sum(x[1] for x in window)
    daily=None
    if len(window)>=18 and coverage>=18*3600:
        # Scale to 24h, label explicitly; uncertainty derives from hourly variability.
        mean_kw=sum(x[2] for x in window)/(coverage/3600)
        daily={"estimated_kwh":round(mean_kw*24,3),"estimated_cost":round(mean_kw*24*tariff,2) if tariff else None,
               "observed_hours":round(coverage/3600,1),"method":"Recent 24-hour coverage-adjusted average",
               "note":"Requires at least 18 monitored hours; assumes tomorrow resembles observed hours."}
    profiles=payload.get("profiles",[])
    if not isinstance(profiles,list) or len(profiles)>30: raise ValueError("at most 30 appliance profiles")
    candidates=[]
    measured=statistics.median(values[-20:]) if values else None
    for p in profiles:
        if not isinstance(p,dict) or not isinstance(p.get("name"),str): raise ValueError("invalid appliance profile")
        name=p["name"].strip()
        if not 1<=len(name)<=50: raise ValueError("invalid profile name")
        amps=number(p.get("amps"),.01,100,"profile current")
        if measured is None or measured<.05: continue
        deviation=abs(amps-measured)
        if deviation<=max(.10,amps*.30):
            candidates.append({"name":name,"reference_amps":round(amps,2),"difference_amps":round(deviation,3)})
    candidates.sort(key=lambda x:x["difference_amps"])
    candidates=candidates[:3]
    advice=[]
    if forecast:
        advice.append("The next-hour estimate assumes the recent load continues. Switch off unused appliances rather than relying on a forecast.")
    else: advice.append("Collect at least 10 seconds of uninterrupted readings before requesting a short-term forecast.")
    if not daily: advice.append("Keep collecting history; tomorrow's estimate needs at least 18 monitored hours in the last 24.")
    if not profiles: advice.append("Add appliance reference currents from known single-appliance readings to enable possible matches.")
    if measured is not None and candidates:
        advice.append("Appliance matches are guesses from current magnitude. Multiple appliances or similar currents cannot be distinguished reliably.")
    if not tariff: advice.append("Enter your actual electricity tariff to estimate cost.")
    return {"forecast":forecast,"tomorrow":daily,"appliance_candidates":candidates,
            "recent_median_amps":round(measured,3) if measured is not None else None,
            "recommendations":advice,"privacy":"Analysis is stateless; submitted readings are not stored on the server."}
