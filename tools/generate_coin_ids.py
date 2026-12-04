#!/usr/bin/env python3
"""Build app/src/main/assets/coin_ids.json: maps the top coins between data providers.

The app uses CoinGecko ids as canonical coin ids. When it falls back to CoinPaprika or
CoinMarketCap it needs to know which of their coins is the same asset, so favourites,
portfolio and alerts keep working. Run before each release:

    python3 -I tools/generate_coin_ids.py

Uses only the Python standard library and public, keyless endpoints.
"""
import gzip
import json
import re
import sys
import time
import urllib.request
from pathlib import Path

TOP = 1000
OUT = Path(__file__).resolve().parents[1] / "app/src/main/assets/coin_ids.json"
UA = "PureCrypto2-tools/1.0"


def get(url):
    for attempt in range(4):
        req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept-Encoding": "gzip"})
        try:
            with urllib.request.urlopen(req, timeout=60) as resp:
                body = resp.read()
                if resp.headers.get("Content-Encoding") == "gzip":
                    body = gzip.decompress(body)
                return json.loads(body)
        except urllib.error.HTTPError as e:
            if e.code == 429 and attempt < 3:
                time.sleep(30 * (attempt + 1))
                continue
            raise
    raise RuntimeError("unreachable")


def norm(name):
    return re.sub(r"[^a-z0-9]", "", name.lower())


def pick(candidates, name, rank, rank_of):
    """Choose the candidate that is the same asset: exact normalized name, else closest rank."""
    if not candidates:
        return None
    same_name = [c for c in candidates if norm(c["name"]) == norm(name)]
    if len(same_name) == 1:
        return same_name[0]
    pool = same_name or candidates
    ranked = [c for c in pool if rank_of(c)]
    if not ranked:
        return same_name[0] if same_name else None
    best = min(ranked, key=lambda c: abs(rank_of(c) - rank))
    tolerance = max(15, rank * 0.5)
    if same_name or abs(rank_of(best) - rank) <= tolerance:
        return best
    return None


def main():
    cg = []
    for page in range(1, TOP // 250 + 1):
        cg += get(
            "https://api.coingecko.com/api/v3/coins/markets?vs_currency=usd"
            f"&order=market_cap_desc&per_page=250&page={page}&sparkline=false"
        )
        time.sleep(3)
    print(f"coingecko: {len(cg)} coins", file=sys.stderr)

    paprika = [c for c in get("https://api.coinpaprika.com/v1/coins") if c.get("is_active")]
    print(f"coinpaprika: {len(paprika)} active coins", file=sys.stderr)

    cmc = get(
        "https://pro-api.coinmarketcap.com/public-api/v1/cryptocurrency/map"
        "?limit=5000&sort=cmc_rank"
    )["data"]
    print(f"coinmarketcap: {len(cmc)} coins", file=sys.stderr)

    by_symbol = lambda items: {
        sym: [c for c in items if c["symbol"].upper() == sym]
        for sym in {c["symbol"].upper() for c in items}
    }
    pp_sym, cmc_sym = by_symbol(paprika), by_symbol(cmc)

    out, seen = [], set()
    for coin in cg:
        if coin["id"] in seen:
            continue
        seen.add(coin["id"])
        sym = coin["symbol"].upper()
        rank = coin.get("market_cap_rank") or TOP
        entry = {"cg": coin["id"], "s": sym, "n": coin["name"]}
        pp = pick(pp_sym.get(sym, []), coin["name"], rank, lambda c: c.get("rank") or 0)
        if pp:
            entry["pp"] = pp["id"]
        cm = pick(cmc_sym.get(sym, []), coin["name"], rank, lambda c: c.get("rank") or 0)
        if cm:
            entry["cmc"] = cm["id"]
        out.append(entry)

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(out, ensure_ascii=False, separators=(",", ":")) + "\n")
    with_pp = sum("pp" in e for e in out)
    with_cmc = sum("cmc" in e for e in out)
    print(f"wrote {OUT} ({len(out)} coins, paprika {with_pp}, cmc {with_cmc})", file=sys.stderr)


if __name__ == "__main__":
    main()
