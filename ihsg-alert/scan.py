"""Scanner harian sinyal Early Breakout + filter IHSG>MA50 (replika aturan Smart Pick, data harga harian).

python3 ihsg-alert/scan.py [--date YYYY-MM-DD]
Aturan sinyal (saat close): posisi >=95% range 52 minggu, naik 2-20%, volume >=3x median 20 hari,
median nilai transaksi >=Rp5 M/hari, harga >=Rp100, IHSG > MA50.
Rencana: beli di open besok; SL = entry-2xATR14; TP = entry+4xATR14; keluar di hari bursa ke-20.
"""
import argparse, concurrent.futures as cf, json, math, time, urllib.error, urllib.request
import pandas as pd

UA = {"User-Agent": "Mozilla/5.0", "Content-Type": "application/json"}
HOLD, MIN_VAL, MAX_GAP = 20, 5e9, 1.10


def http(url, data=None):
    err = None
    for k in range(4):
        try:
            return json.loads(urllib.request.urlopen(urllib.request.Request(url, data, UA), timeout=30).read())
        except urllib.error.HTTPError as e:
            err = e
            if e.code == 404:
                break
        except Exception as e:
            err = e
        time.sleep(4 * (k + 1))
    raise RuntimeError(f"gagal ambil {url}: {err}")


def history(sym):
    r = http(f"https://query1.finance.yahoo.com/v8/finance/chart/{sym}?range=2y&interval=1d")["chart"]["result"][0]
    q = r["indicators"]["quote"][0]
    ix = pd.to_datetime(r["timestamp"], unit="s", utc=True).tz_convert("Asia/Jakarta").normalize().tz_localize(None)
    d = pd.DataFrame({k: q[k] for k in ("open", "high", "low", "close", "volume")}, index=ix, dtype=float)
    return d[~d.index.duplicated(keep="last")].dropna()


def tick(p):
    return 1 if p < 200 else 2 if p < 500 else 5 if p < 2000 else 10 if p < 5000 else 25


def down(p): return int(math.floor(p / tick(p)) * tick(p))
def up(p): return int(math.ceil(p / tick(p)) * tick(p))


def features(d, bull):
    o, h, l, c, v = (d[k] for k in ("open", "high", "low", "close", "volume"))
    pc = c.shift()
    x = pd.DataFrame({"chg": c / pc - 1})
    x["atr"] = pd.concat([h - l, (h - pc).abs(), (l - pc).abs()], axis=1).max(axis=1).rolling(14).mean()
    hi, lo = h.rolling(252, min_periods=200).max(), l.rolling(252, min_periods=200).min()
    x["pos"] = (c - lo) / (hi - lo)
    x["vr"] = v / v.rolling(20).median().shift()
    x["val"] = (c * v).rolling(20).median()
    bad = (x.chg.abs() > .36).rolling(252, min_periods=1).max().astype(bool)
    x["raw"] = (x.pos >= .95) & x.chg.between(.02, .2) & (x.vr >= 3) & (x.val >= MIN_VAL) & (c >= 100) & (v > 0) & ~bad & (x.atr > 0)
    x["bull"] = bull.reindex(d.index).ffill().fillna(False).astype(bool)
    x["sig"] = x.raw & x.bull
    return x


def status(d, i, atr):
    """Nasib sinyal di bar i: (keterangan, entry, sl, tp, hari berjalan)."""
    if i + 1 >= len(d):
        return None
    e = d.open.iloc[i + 1]
    if e >= d.close.iloc[i] * MAX_GAP or d.volume.iloc[i + 1] <= 0:
        return ("BATAL (gap >=10% / tidak ada transaksi)", e, None, None, 1)
    sl, tp = e - 2 * atr, e + 4 * atr
    for n, j in enumerate(range(i + 1, min(i + 1 + HOLD, len(d))), 1):
        b = d.iloc[j]
        if b.low <= sl: return ("KENA SL", e, sl, tp, n)
        if b.high >= tp: return ("KENA TP", e, sl, tp, n)
    return ("KELUAR: batas 20 hari" if n == HOLD else "MASIH JALAN", e, sl, tp, n)


def main():
    a = argparse.ArgumentParser(); a.add_argument("--date"); a = a.parse_args()
    body = {"columns": ["name", "type", "close", "average_volume_90d_calc"], "range": [0, 1500]}
    rows = [r["d"] for r in http("https://scanner.tradingview.com/indonesia/scan", json.dumps(body).encode())["data"]]
    # prafilter longgar; ambang likuiditas sebenarnya (median 20 hari) dihitung dari data harian
    uni = [r[0] for r in rows if r[1] == "stock" and (r[2] or 0) >= 60 and (a.date or (r[2] or 0) * (r[3] or 0) >= 1e9)]
    data, fail = {}, []
    with cf.ThreadPoolExecutor(4) as ex:
        fut = {ex.submit(history, s + ".JK"): s for s in uni}
        for f in cf.as_completed(fut):
            try: data[fut[f]] = f.result()
            except Exception: fail.append(fut[f])
    ih = history("%5EJKSE")
    now = pd.Timestamp.now("Asia/Jakarta")
    today = now.normalize().tz_localize(None)
    cut = pd.Timestamp(a.date) if a.date else today if now.hour * 60 + now.minute >= 16 * 60 + 30 else today - pd.Timedelta(days=1)
    ih = ih[ih.index <= cut]
    data = {s: d[d.index <= cut] for s, d in data.items()}
    day = pd.Series([d.index[-1] for d in data.values() if len(d)]).mode()[0]
    if not a.date and day == today and ih.index[-1] < day:  # Yahoo sering telat utk ^JKSE: pakai close IHSG dari TradingView
        try:
            tv = http("https://scanner.tradingview.com/global/scan", json.dumps({"symbols": {"tickers": ["IDX:COMPOSITE"]}, "columns": ["close"]}).encode())
            ih.loc[day, "close"] = float(tv["data"][0]["d"][0])
        except Exception as e:
            print(f"CATATAN: gagal ambil IHSG terkini ({e})")
    ma = ih.close.rolling(50).mean(); bull = ih.close > ma
    print(f"HARI BURSA TERAKHIR: {day:%Y-%m-%d} | emiten dicek {len(data)}, gagal {len(fail)}")
    if day != today and not a.date: print("CATATAN: belum ada data penutupan hari ini (libur bursa / sesi belum selesai / data telat).")
    if len(fail) > .1 * len(uni): print("PERINGATAN: >10% emiten gagal diambil; hasil tidak lengkap.")
    print(f"IHSG {ih.close.iloc[-1]:.0f} (data {ih.index[-1]:%Y-%m-%d}) vs MA50 {ma.iloc[-1]:.0f} -> FILTER {'ON' if bull.iloc[-1] else 'OFF (tidak ada entry baru)'}")
    if ih.index[-1] < day: print("CATATAN: data IHSG telat dari data saham; filter memakai nilai terakhir.")
    new, watch, run = [], [], []
    for s, d in data.items():
        if len(d) < 200: continue
        x = features(d, bull); free = -1
        for i in range(max(0, len(d) - 2 * HOLD - 2), len(d)):
            if not x.raw.iloc[i]: continue
            c, atr = d.close.iloc[i], x.atr.iloc[i]
            if d.index[i] == day:
                r = (x.vr.iloc[i], s, c, x.chg.iloc[i], x.val.iloc[i], c - 2 * atr, c + 4 * atr, atr)
                if not x.sig.iloc[i]: watch.append(r)
                elif i > free: new.append(r)
            elif x.sig.iloc[i] and i > free:
                st = status(d, i, atr)
                if st[0].startswith("BATAL"): continue
                free = i + st[4]
                if st[0] == "MASIH JALAN" or free == len(d) - 1: run.append((d.index[i], s, st, d.close.iloc[-1]))
    def show(t, L):
        print(f"\n== {t}: {len(L)}")
        for vr, s, c, g, val, sl, tp, atr in sorted(L, reverse=True):
            print(f"{s}: close {c:.0f} ({g:+.1%}), vol {vr:.1f}x, likuiditas Rp{val/1e9:.0f} M/hari | ENTRY open besok ~{c:.0f} (batal jika open >= {up(c*MAX_GAP)}) | SL {down(sl)} ({sl/c-1:.1%}) | TP {down(tp)} ({tp/c-1:+.1%}) | porsi maks {min(.2, .01/(2*atr/c)):.0%} modal | jika open beda: SL=open-{2*atr:.0f}, TP=open+{4*atr:.0f}")
    show("SINYAL BARU", new)
    show("PANTAUAN SAJA, bukan entry (pola ada, filter IHSG OFF)", watch)
    print(f"\n== POSISI DARI SINYAL SEBELUMNYA: {len(run)}")
    for t, s, st, last in sorted(run):
        print(f"{s} (sinyal {t:%d %b}): {st[0]} | entry {st[1]:.0f} SL {down(st[2])} TP {down(st[3])} | close {last:.0f} ({last/st[1]-1:+.1%}) | hari ke-{st[4]}")


if __name__ == "__main__":
    main()
