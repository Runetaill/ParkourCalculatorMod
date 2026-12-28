__kernel void runs10(FILE_ARGS, FIND_ARGS, __global const int* who, __global const int* best, __global volatile int* seen, __global float* ends, __global const int* rest, __global int* next, int items, int nw, ulong seed, int budget) {
    int item = (int) get_global_id(0);
    int win = who[item];
    ulong s = rndSeed((ulong) item, seed);
    __global const int* v = windows + 8 * win;
    __global const int* r = routes + 16 * v[0];
    __global const double* g = goals + 8 * win;
    int first = r[7] + v[1], n = v[2] - v[1], own = v[2] == r[8];
    FILE_WORLD(w, v[0])
    long ns = states;
    ends[item] = 1.0e9f;
    int most = best[win] - 1;
    if (most > WAY) most = WAY;
    if (most < 1 || n > WAY + 8) { next[item] = 0; return; }
    uchar key[WAY];
    float yaw[WAY];
    uchar land[LANDS];
    int lands = 0;
    for (int t = 1; t <= n; t++) {
        int on = stBits[first + t] & F_GROUND, was = stBits[first + t - 1] & F_GROUND;
        if (t == n || (on && !was)) { if (lands == LANDS) lands--; land[lands++] = (uchar) t; }
    }
    double lowY = st[3 * ns + first];
    for (int t = 1; t <= n; t++) if (st[3 * ns + first + t] < lowY) lowY = st[3 * ns + first + t];
    lowY -= 2.0;
    double toLow = 0.0, toHigh = 0.0, toEdge = 0.0;
    int toStage = -1;
    uint spare[WAY / 32 + 2];
    for (int q = 0; q < WAY / 32 + 2; q++) spare[q] = 0;
    for (int t = 0; t < n; t++) {
        long q = first + t + 1;
        int wet = stBits[q] & (F_WATER | F_WEB), up = flagsAt(&w, ifloor(st[q]), ifloor(st[3 * ns + q]), ifloor(st[ns + q])) & K_LADDER;
        if (wet || up || (stBits[q] & stBits[q - 1] & F_GROUND)) spare[t >> 5] |= 1u << (t & 31);
    }
    uint dips = 0;
    for (int l = 0, t = 1; l < lands; l++) {
        double toY = st[3 * ns + first + land[l]] - 0.01;
        for (; t <= land[l]; t++) if (st[3 * ns + first + t - 1] >= toY && st[3 * ns + first + t] < toY && !(stBits[first + t - 1] & F_GROUND)) dips |= 1u << l;
    }
    ulong team = rndSeed((ulong) (item / 32), seed + 77UL);
    float started = 1.0e9f, now = 1.0e9f, asked = 1.0e9f, lowest = 1.0e9f;
    int size = 0, since = 0, stageAt = 0, freed = 0, stale = 0, dirty = 0, until = 0, fresh = 1, bent = 0;

    int step = 0, turn = 0;
    Change a, b;
    float dx[WAY], dz[WAY], mx[WAY], mz[WAY], by_[WAY], parts[4], along[2];
    P p, at;
    a.kind = -1; a.at = 0; a.end = 0; a.held = 0; a.turn = 0.0f; a.last = 0.0f; b = a;
    FILE_STATE(&at, first);
    p = at;
    __global const int* own_ = rest + item;
    __global int* out_ = next + item;
    long m_ = items;
    if (MATES > 0.0f && rndFloat(&s) < MATES && !(own_[m_] & 4)) {
        int mate = item ^ (1 + rndInt(&s, 31));
        if (mate < items && who[mate] == win) {
            __global const int* one = rest + mate;
            if (one[0] > 0 && one[0] <= most && !(one[m_] & 4) && (own_[0] <= 0 || (one[0] <= own_[0] && as_float(one[2 * m_]) < as_float(own_[2 * m_]) * BETTER))) own_ = one;
        }
    }
    if (own_[0] > 0 && own_[0] <= most) {
        size = own_[0]; freed = own_[m_] & 1; dirty = own_[m_] >> 1 & 1; now = as_float(own_[2 * m_]); asked = as_float(own_[3 * m_]); started = as_float(own_[4 * m_]); stale = own_[5 * m_]; until = own_[6 * m_];
        for (int t = 0; t < size; t++) { yaw[t] = as_float(own_[(8 + t) * m_]); key[t] = (uchar) (own_[(8 + WAY + (t >> 2)) * m_] >> ((t & 3) << 3)); }
        stageAt = freed ? lands - 1 : 0;
        fresh = 0;
        step = until > 0 ? 0 : 1;
        if (own_[m_] & 4) { step = 4; until = 0; now = 1.0e9f; asked = 1.0e9f; started = 1.0e9f; stale = 0; }
    }
    for (int used = 0; used < budget;) {
        float factor = 1.0f;
        int i, limit, stage, over = 0, in = 0, to = first, idle = 0;
        if (fresh) {

            size = most;
            if (size > 1 && rndInt(&team, 6) == 0) size--;
            freed = rndFloat(&team) < FREE;
            if (freed) {
                int cut = rndInt(&s, 4) == 0 ? 0 : rndInt(&s, least(n, size));
                float y = oldYaws[first + cut];
                int k = RUN_, j = rndInt(&s, 4) == 0;
                for (int t = 0; t < size; t++) {
                    if (t < cut) { key[t] = (uchar) oldKeys[first + t]; yaw[t] = oldYaws[first + t]; continue; }
                    if (rndInt(&s, 6) == 0) y = oldYaws[first + least(t, n - 1)] + turnOf(&s); else y += rndFloat(&s) * 16.0f - 8.0f;
                    if (rndInt(&s, 6) == 0) { k = heldKeys(&s); j = rndInt(&s, 4) == 0; }
                    key[t] = (uchar) (k | (j || rndInt(&s, 8) == 0 ? JUMP_ : 0)); yaw[t] = y;
                }
            } else {
                int left = n;
                uint drops[WAY / 32 + 2];
                for (int q = 0; q < WAY / 32 + 2; q++) drops[q] = 0;
                while (left > size) {
                    int d = rndInt(&s, n);
                    for (int q = 0; q < 12 && ((drops[d >> 5] >> (d & 31) & 1u) || (q < 9 && !(spare[d >> 5] >> (d & 31) & 1u))); q++) d = rndInt(&s, n);
                    while (drops[d >> 5] >> (d & 31) & 1u) d = d + 1 < n ? d + 1 : 0;
                    drops[d >> 5] |= 1u << (d & 31);
                    left--;
                }
                int to = 0;
                for (int t = 0; t < n && to < WAY; t++) if (!(drops[t >> 5] >> (t & 31) & 1u)) { key[to] = (uchar) oldKeys[first + t]; yaw[to] = oldYaws[first + t]; to++; }
                size = to;
            }
            FILE_STATE(&at, first);
            since = 0; until = 0; stageAt = freed ? lands - 1 : 0; now = 1.0e9f; asked = 1.0e9f; started = 1.0e9f; stale = 0;
            fresh = 0; dirty = 1; step = 4;
        }
        p = at; stage = stageAt; i = since; limit = size;
        a.kind = -1; b.kind = -1;
        if (step == 0) { limit = i + (until > since ? until - since : 1); used += limit - i; }
        else {
            used += size - since;
            if (step == 1) {
                a = changeAt(&s, since, size);
                if (rnd(&s) & 1u) b = changeAt(&s, since + rndInt(&s, size - since), size);
                if ((a.kind == 4 || a.kind == 5) && (b.kind == 4 || b.kind == 5)) b.kind = 0;
                if (a.kind == 6) { a.turn = yaw[a.at]; a.last = yaw[a.end - 1]; }
                if (b.kind == 6) { b.turn = yaw[b.at]; b.last = yaw[b.end - 1]; }
            } else if (step == 2) idle = !dirty;
            else if (step == 3) { idle = bent >= 2; factor = bent == 1 ? 0.3f : 1.0f; }
        }
        float passed = 1.0e9f;
        if (!idle) while (!over && i < limit) {
            int from = i;
            if (b.kind >= 0) from = from_(&b, from, size);
            if (a.kind >= 0) from = from_(&a, from, size);
            int k = key[from];
            float y = yaw[from];
            if (a.kind >= 0) changes_(&a, i, &k, &y);
            if (b.kind >= 0) changes_(&b, i, &k, &y);
            if (step == 3) { float t = by_[i] * factor; y -= t > 30.0f ? 30.0f : (t < -30.0f ? -30.0f : t); }
            int stood = p.ground;
            double high = p.ay, wasX = p.x, wasZ = p.z;
            p.yaw = turnsTo(p.yaw, y);
            tick(&w, &p, k);
            if (step == 2) { dx[i] = (float) (p.x - wasX); dz[i] = (float) (p.z - wasZ); mx[i] = (float) p.mx; mz[i] = (float) p.mz; }
            i++;
            to = first + land[stage];
            if (stage != toStage) { toStage = stage; double toY = st[3 * ns + to]; toLow = toY - 1.0e-4; toHigh = toY + 1.0e-4; toEdge = toY - 0.01; }
            in = p.ground && LE(g[4], p.ay) && LE(p.ay, g[5]) && LE(g[0], p.x) && LE(p.x, g[1]) && LE(g[2], p.z) && LE(p.z, g[3]);
            if (in) { over = 1; stage = lands - 1; to = first + n; }
            else if (p.ground && !stood && stage + 1 < lands && LT(toLow, p.ay) && LT(p.ay, toHigh)) { stage++; over = i == size; }
            else if (freed) {
                over = i == size || LT(p.ay, lowY);
                if (!stood && LT(p.ay, toEdge) && LE(toEdge, high)) { float o = landsOff(&p, st, ns, to, 0, own, g, parts, along); if (o < passed) passed = o; }
            }
            else if ((!stood && !(dips >> stage & 1u) && LT(p.ay, toEdge) && LE(toEdge, high)) || i == size) over = 1;
            if (p.over) over = 2;
        }
        int was = step;

        if (step == 0) {
            turn = 0;
            step = 1;
            if (over) { FILE_STATE(&at, first); since = 0; until = 0; stageAt = freed ? lands - 1 : 0; }
            else { at = p; stageAt = stage; since = i; until = 0; }
            if (over || since + 1 >= size) { FILE_STATE(&at, first); since = 0; stageAt = freed ? lands - 1 : 0; step = 2; turn = 0; }
            continue;
        }
        if (step == 1) { if (++turn >= PER) { step = 0; turn = 0; if (since + 2 >= size) { FILE_STATE(&at, first); since = 0; stageAt = freed ? lands - 1 : 0; step = 2; } } }
        else if (step == 4) { step = 2; turn = 0; }
        else if (step == 2) step = 3;
        else if (++turn & 1) step = 3;
        else if (turn < 2 * BENDS) step = 2;
        else { step = 1; turn = 0; fresh = stale > STUCK; }
        if (idle) { if (was == 2) bent = 9; continue; }
        if (over != 1) { if (was == 2) bent = 9; continue; }
        float off = 4.0f * (float) (lands - 1 - stage) + landsOff(&p, st, ns, to, in, own && stage == lands - 1, g, parts, along);
        if (was == 2) {
            dirty = 0;
            bent = 0;
            if (parts[0] * parts[0] + parts[1] * parts[1] + parts[2] * parts[2] + parts[3] * parts[3] < 1.0e-12f) { bent = 9; continue; }
            bends(&w, key, yaw, dx, dz, mx, mz, (float) at.mx, (float) at.mz, i, parts, along, own && stage == lands - 1, by_);
            for (int t = i; t < size; t++) by_[t] = 0.0f;
            continue;
        }
        if (freed && !in && was == 1 && passed < off) off = passed;
        if (in && !own && p.sprint != ((stBits[to] & F_SPRINT) != 0)) { off += 0.2f; in = 0; }
        if (off < lowest) lowest = off;
        if (in && i < best[win] && off < asked * 0.8f && (own || off < ASK)) {
            asked = off;
            int mark = as_int((float) i * 8.0f + off);
            int wanted = atomic_min(&seen[2 * win], mark) > mark;
            if (!wanted && seen[2 * win + 1] < CAP) wanted = atomic_inc(&seen[2 * win + 1]) < CAP;
            int f = wanted ? atomic_inc(findAt) : mostFinds;
            if (f < mostFinds) {
                __global int* o = finds + (long) f * FIND_INTS;
                o[0] = win; o[1] = i; o[2] = as_int(off); o[3] = item;
                for (int t = 0; t < i; t++) {
                    int src = t;
                    if (b.kind >= 0) src = from_(&b, src, size);
                    if (a.kind >= 0) src = from_(&a, src, size);
                    int k = key[src]; float y = yaw[src];
                    if (a.kind >= 0) changes_(&a, t, &k, &y);
                    if (b.kind >= 0) changes_(&b, t, &k, &y);
                    if (was == 3) { float u = by_[t] * factor; y -= u > 30.0f ? 30.0f : (u < -30.0f ? -30.0f : u); }
                    o[4 + t] = k; o[4 + WAY + t] = as_int(y);
                }
            }
            if (own) stale = 1 << 20;
        }
        float u = rndFloat(&s);
        stale++;
        if (was == 3) {
            if (off < now - 1.0e-4f) {
                now = off; dirty = 1; bent = 9;
                if (off < started) { started = off; stale = 0; }
                for (int t = 0; t < i; t++) { float z = by_[t] * factor; yaw[t] -= z > 30.0f ? 30.0f : (z < -30.0f ? -30.0f : z); }
            } else bent++;
            continue;
        }
        if (off <= now * (1.0f + WARM * u * (1.0f + 2.0f * u * u))) {
            if (off < started) { started = off; stale = 0; }
            now = off; dirty = 1;
            int back = a.kind == 4 || b.kind == 4;
            if (a.kind >= 0) for (int q = since; q < size; q++) {
                int t = back ? size - 1 - (q - since) : q, src = t;
                if (b.kind >= 0) src = from_(&b, src, size);
                src = from_(&a, src, size);
                int k = key[src]; float y = yaw[src];
                changes_(&a, t, &k, &y);
                if (b.kind >= 0) changes_(&b, t, &k, &y);
                key[t] = (uchar) k; yaw[t] = y;
            }
        }
    }
    ends[item] = lowest;
    out_[0] = fresh ? 0 : size;
    if (!fresh) {
        out_[m_] = freed | dirty << 1; out_[2 * m_] = as_int(now); out_[3 * m_] = as_int(asked); out_[4 * m_] = as_int(started); out_[5 * m_] = stale; out_[6 * m_] = since < until ? until : since;
        for (int t = 0; t < size; t++) out_[(8 + t) * m_] = as_int(yaw[t]);
        for (int t = 0; t < size; t += 4) out_[(8 + WAY + (t >> 2)) * m_] = (int) ((uint) key[t] | (uint) (t + 1 < size ? key[t + 1] : 0) << 8 | (uint) (t + 2 < size ? key[t + 2] : 0) << 16 | (uint) (t + 3 < size ? key[t + 3] : 0) << 24);
    }
}
#define REST_INTS (8 + WAY + WAY / 4 + 1)
