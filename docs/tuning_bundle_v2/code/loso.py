"""Leave-one-spoke-out test: learn the 7 weights on 19 spokes, predict the 20th (needs numpy and scipy).

    python code/loso.py

Right tone of a recording = the candidate whose tension is closest to its spoke's gauge tension; softmax cross-entropy
+ 0.01 |w|^2, BFGS from w = (1,0,...,0). The tension model (string or simply supported) is also chosen on the 19 training spokes.
Writes results/loso_per_spoke.csv, loso_weights.csv and loso_metrics.csv.
"""
import numpy as np
from scipy.optimize import minimize
from evaluate import SC, XCOLS, recordings, spokes, metrics, string, supported, gauge, write

R, G = recordings(), gauge()

def learn(recs, model):
    """Weights learned on recs, with an analytic gradient."""
    X = np.zeros((len(recs), SC.N_TONES, 7)); on = np.zeros(X.shape[:2], bool); lab = np.zeros(len(recs), int); r = np.arange(len(recs))
    for i, (s, _, hz, _, x) in enumerate(recs): X[i, :len(hz)] = x; on[i, :len(hz)] = True; lab[i] = np.abs(model(hz) - G[s]).argmin()
    def f(w):
        s = np.where(on, X @ w, -1e9); s -= s.max(1, keepdims=True); p = np.exp(s); p /= p.sum(1, keepdims=True); g = p.copy(); g[r, lab] -= 1
        return -np.log(p[r, lab] + 1e-300).mean() + .01 * w @ w, np.einsum("nk,nkj->j", g, X) / len(r) + .02 * w
    return minimize(f, np.eye(7)[0], jac=True, method="BFGS", options={"maxiter": 200}).x

def choose(w):
    def pick(hz, db, X):                      # SC.pick with other weights
        i = int((X @ w).argmax()); half = [j for j in range(len(hz)) if abs(2 * hz[j] / hz[i] - 1) < SC.HALF_PCT / 100 and db[j] >= db[i] + SC.HALF_DB]
        return max(half, key=lambda j: db[j]) if half else i
    return pick

if __name__ == "__main__":
    rows, ws = [], []
    for s in sorted(G):
        train, best = [r for r in R if r[0] != s], None
        for name, model in (("string", string), ("simply supported", supported)):
            w = learn(train, model); S = spokes(train, choose(w), model); m = metrics([S[q][3] - G[q] for q in S], [G[q] for q in S])[2]
            if best is None or m < best[0]: best = (m, name, model, w)
        _, name, model, w = best; _, _, f, t = spokes([r for r in R if r[0] == s], choose(w), model)[s]
        rows.append((s, name, f, t, G[s], t - G[s])); ws.append([s, name, *(f"{v:.3f}" for v in w)])
    m = metrics([r[5] for r in rows], [r[4] for r in rows])
    write("results/loso_per_spoke.csv", ["held_out_spoke", "model", "f_Hz", "T_sound_kgf", "gauge_kgf", "error_kgf"], [[*r[:2], *(f"{v:.2f}" for v in r[2:])] for r in rows])
    write("results/loso_weights.csv", ["held_out_spoke", "model", *XCOLS], ws)
    write("results/loso_metrics.csv", ["test", "spokes", "MAE_kgf", "RMSE_kgf", "MAPE_pct", "bias_kgf"], [["leave one spoke out, weights learned again", len(rows), *(f"{v:.2f}" for v in m)]])
    print("LOSO  MAE %.2f kgf  RMSE %.2f kgf  MAPE %.2f %%  bias %+.2f kgf" % m)
    print("same as the current results:", "yes" if np.allclose(m[:3], (1.475, 1.845, 2.07), atol=.0101) else "NO")
