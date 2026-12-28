#pragma OPENCL EXTENSION cl_khr_int64_base_atomics : enable
#pragma OPENCL EXTENSION cl_khr_int64_extended_atomics : enable
#ifndef W
#define W 1024
#endif
#ifndef K
#define K 8
#endif
#define H (4 * W)
#define ENDS 64
#define GROUPS 64
#define BINS 64
#define EMPTY 0xffffffffffffffffUL
#define LOWEST -14.0f
#define RANGE 24.0f
#define STEP (65535.0f / RANGE)

FN ulong mixIn(ulong h, long v) { h = (h ^ (ulong) v) * 0x9E3779B97F4A7C15UL; return h ^ h >> 29; }
FN ulong endMix(ulong h) { h = (h ^ h >> 32) * 0xD6E8FEB86659FD93UL; return h ^ h >> 32; }
FN float gauss(ulong* s) { return (rndFloat(s) + rndFloat(s) + rndFloat(s) + rndFloat(s) - 2.0f) * 1.7320508f; }

#define SLOT(b) __global const int* slot = slots + 8 * (b); const int id = slot[0], route = slot[1], s0 = slot[2], n = slot[3], T = slot[4];
#define WAVE_ARGS FILE_ARGS, __global const int* slots, int t, uint launch

FN float4 mood(uint launch, int id) {
    ulong r = rndSeed((ulong) launch, 0x1200000000UL + (ulong) id);
    float4 m;
    m.x = 12.5f * exp(-1.2528f * rndFloat(&r)); m.y = 2.0f + 5.0f * rndFloat(&r); m.z = 0.1f + 0.4f * rndFloat(&r); m.w = 0.3f + 0.7f * rndFloat(&r);
    return m;
}

FN ulong laneOf(uint launch, int id, int t) { return ((ulong) launch << 40) ^ ((ulong) id << 20) ^ (ulong) t; }

FN int action(ulong lane, uint seq, int oldKey, float oldYaw, float yaw, float* wanted) {
    ulong r = rndSeed(lane, seq);
    float u = rndFloat(&r);
    if (u < 0.75f) *wanted = (u < 0.4f ? oldYaw : yaw) + gauss(&r) * (u < 0.4f ? 8.0f : 6.0f);
    else *wanted = rndFloat(&r) * 360.0f - 180.0f;
    r = rndSeed(lane, 0x700000000UL + (ulong) (seq >> 5));
    uint v = rnd(&r);
    if (v & 1u) return oldKey;
    int c = (int) ((v >> 1 & 1023u) * 12u >> 10);
    int key = c < 6 ? 65 : c < 7 ? 69 : c < 8 ? 73 : c < 9 ? 66 : c < 10 ? 64 : c < 11 ? 65 : 1;
    return (v >> 12 & 1023u) < 341u ? key | 16 : key;
}

#define ROWS 11

FN void rowsAt(__local float* rows, __global const double* st, int states, int s0, int n, int t, float coast, int l, int L) {
    int from = max(0, t - 2), at = min(t, n);
    for (int i = l; i < ROWS; i += L) {
        long s = s0 + min(from + i, n), o = s0 + at;
        rows[4 * i] = (float) (st[s] - st[o]) + coast * (float) st[8L * states + s];
        rows[4 * i + 1] = (float) (st[states + s] - st[states + o]) + coast * (float) st[10L * states + s];
        rows[4 * i + 2] = (float) (st[3L * states + s] - st[3L * states + o]);
        rows[4 * i + 3] = (float) st[9L * states + s];
    }
}

FN float scoreOf(float x, float y, float z, float my, __local const float* rows, int n, int t, float perBlock, int* match) {
    float best = -1.0e9f;
    int from = max(0, t - 2), to = min(t + 8, n);
    *match = min(t, n);
    for (int k = from; k <= to; k++) {
        __local const float* r = rows + 4 * (k - from);
        float dx = x - r[0], dz = z - r[1];
        float v = (float) (k - t) - (native_sqrt(dx * dx + dz * dz) + fabs(y - r[2]) + 1.5f * fabs(my - r[3])) * perBlock;
        if (v > best) { best = v; *match = k; }
    }
    return best;
}

FN uint cellOf(const P* p, float x, float y, float z, float mx, float my, float mz) {
    ulong h = mixIn(7, (long) convert_int_rtn(x * 16.0f) << 32 ^ (long) (uint) convert_int_rtn(z * 16.0f));
    h = mixIn(h, (long) convert_int_rtn(mx * 64.0f) << 32 ^ (long) (uint) convert_int_rtn(mz * 64.0f));
    h = mixIn(h, (long) convert_int_rtn(y * 16.0f) << 32 ^ (long) (convert_int_rtn(my * 16.0f) & 0xffff) << 8
            ^ (long) ((p->ground ? 1 : 0) | (p->sprint ? 2 : 0) | (p->psneak ? 4 : 0) | (p->water ? 8 : 0) | (p->jump > 0 ? 16 : 0)));
    return (uint) endMix(h);
}

FN uint groupOf(float y, float my, int ground) {
    ulong h = mixIn(3, (long) convert_int_rte(y * 1000.0f) << 32 ^ (long) (convert_int_rte(my * 1000.0f) << 1 & 0xfffff) ^ (long) (ground != 0));
    return (uint) (endMix(h) >> 20) & (GROUPS - 1);
}

FN int endsLikeOld(const P* p, __global const double* st, __global const int* stBits, int states, long s, int last) {
    if (last) return 1;
    real dy = p->ay - st[3L * states + s], dm = p->my - st[9L * states + s];
    return dy < 1.0e-9 && dy > -1.0e-9 && dm < 1.0e-9 && dm > -1.0e-9 && ((packBits(p) ^ stBits[s]) & (1 | 4 | 16)) == 0;
}

__kernel void w12_start(WAVE_ARGS, __global double* out, __global float* outYaw, __global int* outBits, __global int* outAmp, __global uint* outWay, __global int* count, long N) {
    int b = (int) get_global_id(0);
    SLOT(b)
    P p;
    FILE_STATE(&p, s0);
    long i = (long) b * W;
    storeState(&p, out, outBits, N, i);
    outYaw[i] = p.yaw; outAmp[i] = p.amp; outWay[2 * i] = 0; outWay[2 * i + 1] = 1;
    count[b] = 1;
}

__kernel void w12_expand(WAVE_ARGS, __global const double* in, __global const float* inYaw, __global const int* inBits, __global const int* inAmp, __global const uint* inWay,
        __global const int* count, long N, __global volatile ulong* table, __global volatile ulong* ends, __global volatile ulong* nears2) {
    int b = (int) (get_global_id(0) / W), j = (int) (get_global_id(0) % W);
    int c = count[b];
    SLOT(b)
    if (t >= T || c == 0) return;
    __local float rows[4 * ROWS];
    float4 how = mood(launch, id);
    rowsAt(rows, st, states, s0, n, t + 1, how.y, (int) get_local_id(0), (int) get_local_size(0));
    barrier(CLK_LOCAL_MEM_FENCE);
    FILE_WORLD(w, route)
    int parent = j % c;
    uint act = (uint) (j / c) * K;
    long i = (long) b * W + parent;
    P first;
    loadState(&first, in, inYaw, inBits, inAmp, N, i);
    int match = (int) inWay[2 * i];
    uint way = inWay[2 * i + 1];
    int row = min(match, n - 1);
    int oldKey = oldKeys[s0 + row];
    float oldYaw = oldYaws[s0 + row];
    __global const double* g = goals + 8 * id;
    ulong lane = laneOf(launch, id, t);
    long o = s0 + min(t + 1, n);
    double ox = st[o], oz = st[states + o], oy = st[3L * states + o];
    for (uint a = 0; a < K; a++) {
        uint seq = (act + a) * W + (uint) parent;
        float wanted;
        int key = action(lane, seq, oldKey, oldYaw, first.yaw, &wanted);
        P p = first;
        p.yaw = followYaw(first.yaw, wanted);
        tick(&w, &p, key);
        float mx = (float) p.mx, my = (float) p.my, mz = (float) p.mz, x = (float) (p.x - ox), y = (float) (p.ay - oy), z = (float) (p.z - oz);
        int m;
        float score = scoreOf(x + how.y * mx, y, z + how.y * mz, my, rows, n, t + 1, how.x, &m);
        if (p.over || score < LOWEST) continue;
        uint rank = 65535u - (uint) clamp((score - LOWEST) * STEP, 0.0f, 65535.0f);
        atom_min(&table[(long) b * H + (cellOf(&p, x, y, z, mx, my, mz) & (H - 1))], (ulong) rank << 48 | (ulong) (m - t + 1) << 44 | (ulong) groupOf(y, my, p.ground) << 38 | (ulong) seq);
        if (p.ground && LE(g[0], p.x) && LE(p.x, g[1]) && LE(g[2], p.z) && LE(p.z, g[3]) && LE(g[4], p.ay) && LE(p.ay, g[5]) && endsLikeOld(&p, st, stBits, states, s0 + n, NONZERO(g[6]))) {
            float dx = (float) (p.x - st[s0 + n]) + 7.0f * (float) (p.mx - st[8L * states + s0 + n]), dz = (float) (p.z - st[states + s0 + n]) + 7.0f * (float) (p.mz - st[10L * states + s0 + n]);
            uint off = (uint) min((dx * dx + dz * dz) * 100000.0f, 16777215.0f);
            uint e = (uint) endMix(mixIn(mixIn(mixIn(mixIn(5, ifloor(p.x * 40.0)), ifloor(p.z * 40.0)), ifloor(p.mx * 64.0)), ifloor(p.mz * 64.0))) & (ENDS - 1);
            atom_min(&ends[(long) b * ENDS + e], (ulong) t << 56 | (ulong) off << 32 | (ulong) seq);
        }
        if (t + 1 == T) {
            uint schedule = p.ground != first.ground ? (way * 31u + (uint) t * 2u + (uint) p.ground) * 0x9E3779B1u : way;
            atom_min(&nears2[(long) b * ENDS + (schedule >> 20 & (ENDS - 1))], (ulong) rank << 48 | (ulong) seq);
        }
    }
}

__kernel void w12_keep(WAVE_ARGS, __global const double* in, __global const float* inYaw, __global const int* inBits, __global const int* inAmp, __global const uint* inWay,
        __global int* count, long N, __global ulong* table, __global uint* log, __global uchar* logMatch,
        __global double* out, __global float* outYaw, __global int* outBits, __global int* outAmp, __global uint* outWay,
        __local uint* top, __local uint* hist, __local float* cut) {
    int l = (int) get_local_id(0), L = (int) get_local_size(0), b = (int) (get_global_id(0) / L);
    SLOT(b)
    float4 how = mood(launch, id);
    __global ulong* mine = table + (long) b * H;
    __global uint* winners = log + (long) t * N + (long) b * W;
    __global uchar* matches = logMatch + (long) t * N + (long) b * W;
    if (t >= T) return;
    for (int i = l; i < GROUPS; i += L) { top[i] = 65535u; cut[i] = 0.0f; }
    for (int i = l; i < GROUPS * BINS + 2; i += L) hist[i] = 0;
    barrier(CLK_LOCAL_MEM_FENCE);
    for (int i = l; i < H; i += L) { ulong v = mine[i]; if (v != EMPTY) atomic_min(&top[(uint) (v >> 38) & (GROUPS - 1)], (uint) (v >> 48)); }
    barrier(CLK_LOCAL_MEM_FENCE);
    for (int i = l; i < H; i += L) {
        ulong v = mine[i];
        if (v == EMPTY) continue;
        uint g = (uint) (v >> 38) & (GROUPS - 1), bin = ((uint) (v >> 48) - top[g]) >> 8;
        atomic_inc(&hist[g * BINS + min(bin, (uint) (BINS - 1))]);
    }
    barrier(CLK_LOCAL_MEM_FENCE);
    if (l == 0) {
        uint size[GROUPS]; float share[GROUPS]; uint all = 0; float least = 65535.0f;
        for (int g = 0; g < GROUPS; g++) { size[g] = 0; for (int i = 0; i < BINS; i++) size[g] += hist[g * BINS + i]; all += size[g]; least = min(least, (float) top[g]); }
        for (int g = 0; g < GROUPS; g++) share[g] = exp(-how.w * ((float) top[g] - least) / STEP);
        float sure = all <= W ? 1.0e9f : (1.0f - how.z) * W, low = 0.0f, high = 2.0f * W;
        for (int k = 0; k < 20; k++) { float mid = 0.5f * (low + high), sum = 0.0f; for (int g = 0; g < GROUPS; g++) sum += min((float) size[g], mid * share[g]); if (sum < sure) low = mid; else high = mid; }
        float took = 0.0f;
        for (int g = 0; g < GROUPS; g++) {
            float quota = all <= W ? 1.0e9f : min((float) size[g], low * share[g]), left = quota;
            int i = 0;
            while (i < BINS && left >= (float) hist[g * BINS + i]) left -= (float) hist[g * BINS + i++];
            cut[g] = i == BINS ? 1.0e6f : (float) i + left / (float) hist[g * BINS + i];
            took += min(quota, (float) size[g]);
        }
        cut[GROUPS] = all <= W ? 0.0f : max(0.0f, (0.98f * W - took) / max((float) all - took, 1.0f));
        for (int g = 0; g < GROUPS; g++) hist[g] = 0;
    }
    barrier(CLK_LOCAL_MEM_FENCE);
    ulong lane = laneOf(launch, id, t);
    for (int pass = 0; pass < 2; pass++) {
        for (int i = l; i < H; i += L) {
            ulong v = mine[i];
            if (v == EMPTY) continue;
            if (pass) mine[i] = EMPTY;
            uint g = (uint) (v >> 38) & (GROUPS - 1), bin = min(((uint) (v >> 48) - top[g]) >> 8, (uint) (BINS - 1));
            float edge = cut[g] - (float) bin;
            ulong r = rndSeed(lane, ~v);
            if (!(edge >= 1.0f || edge > 0.0f && rndFloat(&r) < edge || rndFloat(&r) < cut[GROUPS])) continue;
            uint at = atomic_inc(&hist[g]);
            if (!pass || at >= W) continue;
            winners[at] = (uint) v;
            matches[at] = (uchar) (v >> 44 & 15);
        }
        barrier(CLK_LOCAL_MEM_FENCE | CLK_GLOBAL_MEM_FENCE);
        if (l == 0 && !pass) { uint sum = 0; for (int g = 0; g < GROUPS; g++) { uint some = hist[g]; hist[g] = sum; sum += some; } hist[GROUPS] = sum; }
        barrier(CLK_LOCAL_MEM_FENCE);
    }
    int kept = min((int) hist[GROUPS], W);
    FILE_WORLD(w, route)
    for (int j = l; j < kept; j += L) {
        uint seq = winners[j];
        long i = (long) b * W + seq % W, o = (long) b * W + j;
        P p;
        loadState(&p, in, inYaw, inBits, inAmp, N, i);
        int match = (int) inWay[2 * i], row = match < n ? match : n - 1;
        uint way = inWay[2 * i + 1];
        int ground = p.ground;
        float wanted;
        int key = action(lane, seq, oldKeys[s0 + row], oldYaws[s0 + row], p.yaw, &wanted);
        p.yaw = followYaw(p.yaw, wanted);
        tick(&w, &p, key);
        storeState(&p, out, outBits, N, o);
        outYaw[o] = p.yaw; outAmp[o] = p.amp;
        outWay[2 * o] = (uint) (t - 1 + matches[j]);
        outWay[2 * o + 1] = p.ground != ground ? (way * 31u + (uint) t * 2u + (uint) p.ground) * 0x9E3779B1u : way;
    }
    barrier(CLK_LOCAL_MEM_FENCE);
    if (l == 0) count[b] = kept;
}

__kernel void w12_ways(WAVE_ARGS, long N, __global const uint* log, __global const uchar* logMatch, __global const ulong* ends, int kind, FIND_ARGS) {
    long e = get_global_id(0);
    ulong v = ends[e];
    if (v == EMPTY) return;
    int b = (int) (e / ENDS);
    SLOT(b)
    int last = kind == 0 ? (int) (v >> 56) : T - 1;
    uint seqs[WAY]; uchar match[WAY];
    uint seq = (uint) v;
    for (int s = last; s >= 0; s--) {
        seqs[s] = seq;
        if (s == 0) { match[0] = 0; break; }
        long at = (long) (s - 1) * N + (long) b * W + seq % W;
        match[s] = (uchar) (s - 2 + logMatch[at]);
        seq = log[at];
    }
    int f = atomic_inc(findAt);
    if (f >= mostFinds) return;
    __global int* o = finds + (long) f * FIND_INTS;
    o[0] = id; o[1] = last + 1; o[2] = kind == 0 ? (int) (v >> 32 & 0xffffffUL) : (int) (v >> 48); o[3] = kind;
    FILE_WORLD(w, route)
    P p;
    FILE_STATE(&p, s0);
    for (int s = 0; s <= last; s++) {
        int row = match[s] < n ? match[s] : n - 1;
        float wanted;
        int key = action(laneOf(launch, id, s), seqs[s], oldKeys[s0 + row], oldYaws[s0 + row], p.yaw, &wanted);
        o[4 + s] = key; o[4 + WAY + s] = as_int(wanted);
        p.yaw = followYaw(p.yaw, wanted);
        tick(&w, &p, key);
    }
}
