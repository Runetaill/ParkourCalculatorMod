#define REACHES 16
#define SOONEST 17
#define PLACE (1 + SOONEST + REACHES)
#define PROBES 8
#define FIRST_TICK (1 << 20)
#define JOB 8
#define EXPLORES 0
#define EVOLVES 1
#define REPAIRS 2
#define NEARS 4
#define TRIES 4
#define LATER_TICKS 3
#define MOST_BASE 64
#ifndef ONWARD
#define ONWARD 1
#endif
#ifndef GAIN
#define GAIN 1
#endif
#ifndef CLOSER
#define CLOSER 1.0f
#endif
#ifndef EACH
#define EACH 32
#endif
#ifndef SHORT_
#define SHORT_ 10
#define SPREAD_ 21
#endif

__constant float reachX[8] = {1.0f, 0.9238795f, 0.70710677f, 0.38268343f, 0.0f, -0.38268343f, -0.70710677f, -0.9238795f};
__constant float reachZ[8] = {0.0f, 0.38268343f, 0.70710677f, 0.9238795f, 1.0f, 0.9238795f, 0.70710677f, 0.38268343f};

typedef struct {
    __global const int* area;
    __global const double* edges;
    __global const double* tops;
    __global const int* topAt;
    __global const int* topIn;
    __global volatile int* marks;
    __global volatile int* places;
    __global volatile int* soonest;
} Ground;

FN uint mixed(uint a) { a ^= a >> 16; a *= 0x7feb352du; a ^= a >> 15; a *= 0x846ca68bu; return a ^ a >> 16; }

FN int raises(__global volatile int* at, int value, int gain) {
    return value > *at + gain && atomic_max(at, value) + gain < value;
}

FN int wayOf(const P* p) {
    float mx = (float) p->mx, mz = (float) p->mz;
    float speed = froot(mx * mx + mz * mz);
    if (speed < 0.03f) return 0;
    float ax = fabs_(mx), az = fabs_(mz);
    int side = az < ax * 0.41421357f ? (mx > 0.0f ? 0 : 4) : (ax < az * 0.41421357f ? (mz > 0.0f ? 2 : 6) : (mx > 0.0f ? (mz > 0.0f ? 1 : 7) : (mz > 0.0f ? 3 : 5)));
    return 1 + side + (speed > 0.13f ? 8 : 0);
}

FN int isNews(const Ground* g, const World* w, const P* p, int tick, int kind) {
    float x = (float) (p->x - (double) w->x0), z = (float) (p->z - (double) w->z0);
    uint high = (uint) (int) ((p->ay - (double) w->y0) * 16.0 + 0.5);
    uint id = mixed(((uint) (int) x << 16 | (uint) (int) z) + mixed(high << 2 | (uint) kind)) | 1u;
    uint at = mixed(id + 77u);
    __global volatile int* place = 0;
    for (int q = 0; q < PROBES; q++) {
        __global volatile int* one = g->places + (size_t) ((at + (uint) q) & (uint) (g->area[4] - 1)) * PLACE;
        int was = one[0];
        if (was == 0) was = atomic_cmpxchg(one, 0, (int) id);
        if (was == 0 || was == (int) id) { place = one; break; }
    }
    if (!place) return 0;
    int news = raises(place + 1 + wayOf(p), FIRST_TICK - tick, 0);
    if (kind == 1) {
        float rx = x + 7.0f * (float) p->mx, rz = z + 7.0f * (float) p->mz;
        for (int q = 0; q < REACHES / 2; q++) {
            float far = rx * reachX[q] + rz * reachZ[q];
            news |= raises(place + 1 + SOONEST + q, (int) ((4096.0f + far) * 256.0f), GAIN);
            news |= raises(place + 1 + SOONEST + REACHES / 2 + q, (int) ((4096.0f - far) * 256.0f), GAIN);
        }
    }
    return news;
}

FN float outsideOf(double at, double low, double high) { return LT(at, low) ? (float) (at - low) : (LT(high, at) ? (float) (at - high) : 0.0f); }

FN float topOff(__global const double* top, double x, double z) {
    float ox = outsideOf(x, top[0], top[1]), oz = outsideOf(z, top[2], top[3]);
    return froot(ox * ox + oz * oz);
}

FN int isNear(const Ground* g, const P* p, double x, double y, double z, int job) {
    int cx = ifloor(x) - g->area[0], cz = ifloor(z) - g->area[1];
    if (cx < 0 || cz < 0 || cx >= g->area[2] || cz >= g->area[3]) return 0;
    int from = g->topAt[cx * g->area[3] + cz], to = g->topAt[cx * g->area[3] + cz + 1], end = to;
    while (from < to) {
        int mid = (from + to) >> 1;
        if (LE(g->tops[6 * g->topIn[mid] + 4], y)) to = mid; else from = mid + 1;
    }
    int near = 0;
    for (int q = from; q < end; q++) {
        int t = g->topIn[q];
        __global const double* top = g->tops + 6 * t;
        if (LT(top[4], p->ay)) break;
        __global volatile int* mark = g->marks + t * NEARS + (job & (NEARS - 1));
        int known = *mark;
        if (known == 0) continue;
        float off = topOff(top, x, z) + (top[5] != 0.0 ? topOff(top, p->x, p->z) : 0.0f);
        int own = as_int(off);
        if (off < as_float(known) * CLOSER && !(p->ground && off == 0.0f) && atomic_min(mark, own) > own) near = 1;
    }
    return near;
}

FN float headsTo(const P* p, float x, float z) {
    return atan2((float) p->x - x, z - (float) p->z) * 57.29578f;
}
FN float anyTurn(ulong* s) { return rndFloat(s) * 360.0f - 180.0f; }

__kernel void searches(WORLD_ARGS, FIND_ARGS, __global const double* st, __global const float* stYaw, __global const int* stBits, __global const int* stAmp, int jobs,
        __global const int* job, __global const int* jobKeys, __global const float* jobYaws, __global const int* area, __global const double* edges, __global const double* tops,
        __global const int* topAt, __global const int* topIn, __global volatile int* marks, __global volatile int* places, __global volatile int* soonest,
        __global volatile int* counts, ulong seed, int budget) {
    int item = (int) get_global_id(0);
    int own = (item / EACH) % jobs;
    ulong s = rndSeed((ulong) item, seed), team = rndSeed((ulong) (item / 32), seed + 77UL);
    WORLD_INIT
    Ground g;
    g.area = area; g.edges = edges; g.tops = tops; g.topAt = topAt; g.topIn = topIn; g.marks = marks; g.places = places; g.soonest = soonest;
    __global const int* v = job + JOB * own;
    int startTick = v[0], base = v[1], mode = v[2], target = v[3], held = v[4];
    float heldYaw = as_float(v[5]);
    uchar key[WAY];
    float yaw[WAY];
    float dx[MOST_BASE], dz[MOST_BASE], mx[MOST_BASE], mz[MOST_BASE], by_[MOST_BASE], parts[4], along[2];
    for (int t = 0; t < base; t++) { key[t] = (uchar) jobKeys[MOST_BASE * own + t]; yaw[t] = jobYaws[MOST_BASE * own + t]; }
    P start, at, p;
    loadState(&start, st, stYaw, stBits, stAmp, jobs, own);
    at = start;
    __global const double* aim = tops + 6 * (target < 0 ? 0 : target);
    float now = 1.0e9f;
    int since = 0, turn = 0, bent = 9, used = 0, runs = 0, behind = 0, fresh = 0;
    P last;
    parts[0] = 0.0f; parts[1] = 0.0f; along[0] = 0.0f; along[1] = 0.0f;
    Change a, b;
    while (used < budget) {
        a.kind = -1; a.at = 0; a.end = 0; a.held = 0; a.turn = 0.0f; a.last = 0.0f; b = a;
        int step = 1, i = 0, limit = base, idle = 0;
        float factor = 1.0f;
        if (mode == EXPLORES) {
            if (!fresh || behind + SHORT_ + SPREAD_ > WAY) { behind = 0; at = start; } else at = last;
            fresh = 0;
            i = behind;
            limit = behind + SHORT_ + rndInt(&team, SPREAD_);
        }
        else if (mode == EVOLVES) { step = turn == 0 ? 0 : 1; turn = turn == TRIES ? 0 : turn + 1; }
        else {
            int part = turn < 7 ? turn : 7 + (turn - 7) % (TRIES + 3);
            step = part == 0 ? 1 : (part < 7 ? (part & 1 ? 2 : 3) : (part == 7 ? 0 : (part < 8 + TRIES ? 1 : (part == 8 + TRIES ? 2 : 3))));
            turn++;
        }
        if (step == 0) {
            int next = base > 2 ? rndInt(&team, base - 1) : 0;
            if (next < since) { at = start; since = 0; }
            limit = next;
            p = at; i = since;
        } else if (step == 1 && mode != EXPLORES) {
            p = at; i = since;
            if (mode == REPAIRS) limit = least(base + LATER_TICKS, MOST_BASE);
            if (!(mode == REPAIRS && turn == 1 && (item & 31) == 0)) {
                a = changeAt(&s, since, base);
                if (rnd(&s) & 1u) b = changeAt(&s, since + rndInt(&s, base - since), base);
                if ((a.kind == 4 || a.kind == 5) && (b.kind == 4 || b.kind == 5)) b.kind = 0;
                if (a.kind == 6) { a.turn = yaw[a.at]; a.last = yaw[a.end - 1]; }
                if (b.kind == 6) { b.turn = yaw[b.at]; b.last = yaw[b.end - 1]; }
            }
        } else {
            p = mode == EXPLORES ? at : start;
            if (step == 3) idle = bent > 1;
        }
        used += limit - i > 0 ? limit - i : 0;
        if (idle) continue;
        int k = held, before = held, wanted = 0, crossed = 0, held_ = heldKeys(&s), jumps = rndInt(&s, 4) == 0;
        float y = heldYaw, beforeYaw = heldYaw, off = 9.0f, drawn = 0.0f;
        if (i > 0) { before = key[i - 1]; beforeYaw = yaw[i - 1]; }
        if (mode == EXPLORES) {
            drawn = rndInt(&s, 3) > 0 ? anyTurn(&s) : headsTo(&p, (float) edges[6] + rndFloat(&s) * (float) (edges[7] - edges[6]), (float) edges[10] + rndFloat(&s) * (float) (edges[11] - edges[10]));
        }
        int first = i, over = 0;
        while (i < limit && !over) {
            if (mode == EXPLORES) {
                drawn = rndInt(&s, 5) == 0 ? anyTurn(&s) : drawn + rndFloat(&s) * 20.0f - 10.0f;
                if (rndInt(&s, 5) == 0) { held_ = heldKeys(&s); jumps = rndInt(&s, 4) == 0; }
                k = held_ | (jumps || rndInt(&s, 8) == 0 ? JUMP_ : 0);
                y = drawn;
            } else {
                int from = i < base ? i : base - 1;
                if (b.kind >= 0) from = from_(&b, from, base);
                if (a.kind >= 0) from = from_(&a, from, base);
                k = key[from]; y = yaw[from];
                if (a.kind >= 0) changes_(&a, i, &k, &y);
                if (b.kind >= 0) changes_(&b, i, &k, &y);
                if (step == 3) { float t = by_[i] * factor; y -= t > 40.0f ? 40.0f : (t < -40.0f ? -40.0f : t); }
            }
            if (p.web && before >= 0) { k = before; y = beforeYaw; }
            before = k; beforeYaw = y;
            if (mode == EXPLORES) { key[i] = (uchar) k; yaw[i] = y; }
            double wasX = p.x, wasY = p.ay, wasZ = p.z;
            p.yaw = y;
            tick(&w, &p, k);
            if (step == 2) { dx[i] = (float) (p.x - wasX); dz[i] = (float) (p.z - wasZ); mx[i] = (float) p.mx; mz[i] = (float) p.mz; }
            i++;
            int tickNow = startTick + i;
            if (p.over || LT(p.x, edges[0]) || LT(edges[1], p.x) || LT(p.ay, edges[2]) || LT(edges[3], p.ay) || LT(p.z, edges[4]) || LT(edges[5], p.z)) { over = 2; break; }
            if (area[5] < 0x7fffffff) {
                float ox = outsideOf(p.x, edges[6], edges[7]), oz = outsideOf(p.z, edges[10], edges[11]);
                float left = froot(ox * ox + oz * oz) * 2.7777777f - 1.0f;
                if (tickNow >= area[5] || (float) tickNow + left >= (float) area[5]) { over = 2; break; }
            }
            if (LT(p.ay, wasY)) {
                if (isNear(&g, &p, wasX, wasY, wasZ, own)) wanted = i;
                if (mode == REPAIRS && step > 0 && LE(aim[4], wasY) && LE(p.ay, aim[4])) {
                    crossed = 1;
                    float ox = outsideOf(wasX, aim[0], aim[1]), oz = outsideOf(wasZ, aim[2], aim[3]);
                    int early = ox != 0.0f || oz != 0.0f;
                    off = topOff(aim, wasX, wasZ) + (aim[5] != 0.0 ? topOff(aim, p.x, p.z) : 0.0f);
                    if (!early && aim[5] != 0.0) { ox = outsideOf(p.x, aim[0], aim[1]); oz = outsideOf(p.z, aim[2], aim[3]); }
                    parts[2] = ox < 0.0f ? ox - 2.0e-5f : (ox > 0.0f ? ox + 2.0e-5f : 0.0f);
                    parts[3] = oz < 0.0f ? oz - 2.0e-5f : (oz > 0.0f ? oz + 2.0e-5f : 0.0f);
                    if (early) i--;
                    over = early ? 3 : 1;
                }
            }
            if (p.ground || p.water || (p.medium & 8)) {
                if (isNews(&g, &w, &p, tickNow, p.ground ? 1 : (p.water ? 2 : 3))) {
                    wanted = i + (over == 3);
                    if (ONWARD && mode == EXPLORES) { last = p; fresh = 1; behind = i; }
                }
                if (LE(edges[6], p.x) && LE(p.x, edges[7]) && LE(edges[8] - 0.01, p.ay) && LE(p.ay, edges[9] + 0.01) && LE(edges[10], p.z) && LE(p.z, edges[11])) {
                    if (raises(soonest, FIRST_TICK - tickNow, 0)) wanted = i + (over == 3);
                    over = over ? over : 1;
                }
            }
        }
        int count = i + (over == 3);
        runs += count - first;
        if (step == 0) { at = p; since = over ? 0 : i; if (over) at = start; }
        if (wanted > 0) {
            int f = atomic_inc(findAt);
            if (f < mostFinds) {
                __global int* o = finds + (long) f * FIND_INTS;
                o[0] = own; o[1] = wanted; o[2] = as_int(crossed ? off : -1.0f); o[3] = mode;
                for (int t = 0; t < wanted; t++) {
                    int kt; float yt;
                    int src = mode == EXPLORES || t < base ? t : base - 1;
                    if (b.kind >= 0) src = from_(&b, src, base);
                    if (a.kind >= 0) src = from_(&a, src, base);
                    kt = key[src]; yt = yaw[src];
                    if (a.kind >= 0) changes_(&a, t, &kt, &yt);
                    if (b.kind >= 0) changes_(&b, t, &kt, &yt);
                    if (step == 3) { float u = by_[t] * factor; yt -= u > 40.0f ? 40.0f : (u < -40.0f ? -40.0f : u); }
                    o[4 + t] = kt; o[4 + WAY + t] = as_int(yt);
                }
            }
        }
        if (mode != REPAIRS || step == 0) continue;
        if (step == 2) {
            bent = 9;
            if (crossed && off > 0.0f) {
                bends(&w, key, yaw, dx, dz, mx, mz, (float) start.mx, (float) start.mz, i, parts, along, 1, by_);
                for (int t = i; t < MOST_BASE; t++) by_[t] = 0.0f;
                bent = 0;
            }
            continue;
        }
        if (step == 3) bent = 9;
        if (!crossed || off >= 1.5f) continue;
        if (off == 0.0f && p.ground) { mode = EVOLVES; at = start; since = 0; turn = 0; }
        if (turn == 1 || off < now || off == 0.0f) {
            now = off;
            int size = count, back = a.kind != 5 && b.kind != 5, last = base - 1, lastKey = key[last];
            float lastYaw = yaw[last];
            for (int q = 0; q < size; q++) {
                int t = back ? size - 1 - q : q, src = t < base ? t : base - 1;
                if (b.kind >= 0) src = from_(&b, src, base);
                if (a.kind >= 0) src = from_(&a, src, base);
                int kt = src == last ? lastKey : key[src]; float yt = src == last ? lastYaw : yaw[src];
                if (a.kind >= 0) changes_(&a, t, &kt, &yt);
                if (b.kind >= 0) changes_(&b, t, &kt, &yt);
                if (step == 3) { float u = by_[t] * factor; yt -= u > 40.0f ? 40.0f : (u < -40.0f ? -40.0f : u); }
                key[t] = (uchar) kt; yaw[t] = yt;
            }
            base = size;
            if (since + 2 >= base || step == 3) { at = start; since = 0; }
        }
    }
    atomic_add(counts, (runs + 32) >> 6);
}
