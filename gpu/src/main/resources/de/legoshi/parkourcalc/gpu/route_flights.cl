#define LANES 64
#define KIND_LOST 0
#define KIND_GROUND 1
#define KIND_HUNG 2
#define KIND_LOOSE 3
#define ON_LADDER 8
#define IN_FLUID 6
#define PACE 40.0f
#define JUMPY 20.0f
#define TOP_INTS 4
#define TOP_REALS 6
#define NEW_INTS 12
#define NEAR_INTS 20
#define NEAR_SLOTS 8
#define NEAR_FAR 8191
#define NEAR_GRAINS 2700.0f
#define NOBODY (-1)
#define NO_FLIGHT 0xffffffffu
#define FLIGHT_BITS 19
#define REACH_BITS 3
#define REACH_LEVELS 7
#define REACH_CARRY 8.0f
#define CELL 0.25f
#define SPEED_CELL 0.06f
#define PROBES 8

#define MAP_ARGS __global const int* stTick, __global const int* stTop, __global const int* stMedium, __global const double* topReals, __global const int* tops, __global const int* linkTop, \
    __global const double* aims, __global const float* linkShare, __global const int* ceilings, __global const int* grid

typedef struct { int kind, ticks, crossed, ceiled; float miss; double x, z; } End;
typedef struct { int walks, stops, sneaks, swims; } Ways;
typedef struct { int start, link, slot; ulong g, s; } Pick;

FN Spot topSpot(__global const double* topReals, int top) { return spotAt(topReals + TOP_REALS * top); }

FN void flightDraws(Flight* q, Ways* v, const P* p, float aim, int ceiling, ulong* g, ulong* s) {
    int hangs = !p->ground && p->medium != 0, flying = !p->ground && !hangs, up = p->ground && p->my > 0.1, walks = !hangs && !flying && !up && rndInt(g, 8) == 0;
    q->runs = rndInt(g, 5) < 2 ? 0 : min(1 + (int) (-3.5f * native_log(1.0f - rndFloat(g))), 40);
    q->bent = rndInt(g, 100) < 35 ? 1 + rndInt(g, 9) : 0;
    q->jump = !walks && !hangs && !flying && !up;
    v->walks = walks;
    v->stops = walks ? rndInt(g, 3) == 0 : 0;
    v->sneaks = 0;
    v->swims = 0;
    float wide = 80.0f * native_exp(-4.0f * rndFloat(s));
    q->run = rndInt(s, 4) ? wide * spreads(s) : 360.0f * rndFloat(s);
    if (flying || up) {
        q->runs = 0;
        q->bent = rnd(g) & 1 ? rndInt(g, 8) : 0;
    }
    if (hangs) {
        q->runs = rndInt(g, 4) ? rndInt(g, 24) : 0;
        v->stops = (int) (rnd(g) & 1);
        v->sneaks = rndInt(g, 6) == 0;
        v->swims = (p->medium & IN_FLUID) && rndInt(g, 4) ? JUMP_ : 0;
        q->run = (rnd(s) & 1 ? 90.0f * (float) rndInt(s, 4) : 360.0f * rndFloat(s)) - aim;
    }
    q->edge = 0;
    q->far = 0.0f;
    q->start = 0;
    q->after = rndInt(s, 3) ? KEEPS_ON : rnd(s) & 1 ? KEEPS_LEFT : KEEPS_RIGHT;
    q->before = q->after;
    if (!hangs) q->run += leanOf(q->before);
    q->side = rnd(s) & 1 ? 1 : -1;
    q->rests = rndInt(s, 4) == 0;
    q->off = wide * spreads(s);
    q->turn = 2.2f * wide * spreads(s);
    q->share = rndInt(s, 3) ? 1.1f * rndFloat(s) : 0.0f;
    q->px = rndFloat(s);
    q->pz = rndFloat(s);
    q->cap = rndInt(s, 4) ? ceiling : UNKNOWN;
}

FN int linkOf(__global const int* tops, __global const float* linkShare, int top, ulong* g) {
    int from = tops[TOP_INTS * top], low = from, high = from + tops[TOP_INTS * top + 1] - 1;
    float r = rndFloat(g);
    while (low < high) {
        int mid = (low + high) >> 1;
        if (linkShare[mid] <= r) low = mid + 1;
        else high = mid;
    }
    return low;
}

FN float awayFrom(const Spot* t, double atX, double atZ) {
    float x = outside(t->x0, t->x1, atX), z = outside(t->z0, t->z1, atZ);
    return native_sqrt(x * x + z * z);
}

FN Pick picks(__global const int* starts, __global const int* stTop, __global const int* tops, __global const float* linkShare, __global const int* misses, ulong seed, uint flight) {
    Pick k;
    k.g = rndSeed((ulong) (flight / LANES), seed);
    k.s = rndSeed((ulong) flight, seed ^ 0x5bd1e995UL);
    k.start = starts[flight / LANES];
    k.link = linkOf(tops, linkShare, stTop[k.start], &k.g);
    k.slot = NOBODY;
    if (rndInt(&k.g, 4)) {
        int slot = NEAR_SLOTS * k.link + rndInt(&k.g, NEAR_SLOTS);
        if (misses[NEAR_INTS * slot + 19] != NEAR_FAR) {
            k.slot = slot;
            if (rndInt(&k.g, 4)) k.start = misses[NEAR_INTS * slot];
        }
    }
    return k;
}

FN void flightChanged(Flight* q, ulong* s) {
    for (int more = 1 + rndInt(s, 3); more > 0; more--) {
        float turn = 30.0f * native_exp(-4.0f * rndFloat(s)) * spreads(s);
        int what = rndInt(s, 9), step = rnd(s) & 1 ? 1 : -1;
        if (what == 0) q->run += turn;
        if (what == 1) q->off += turn;
        if (what == 2) q->turn += turn;
        if (what == 3) q->bent = max(q->bent + step, 0);
        if (what == 4) q->runs = max(q->runs + step, 0);
        if (what == 5) {
            float bow = (float) q->side * q->share + 0.3f * spreads(s);
            q->side = bow < 0.0f ? -1 : 1;
            q->share = min(fabs(bow), 1.1f);
        }
        if (what == 6) {
            q->px = rndFloat(s);
            q->pz = rndFloat(s);
        }
        if (what == 7) q->rests = !q->rests;
        if (what == 8) q->after = rnd(s) & 1 ? KEEPS_ON : rnd(s) & 1 ? KEEPS_LEFT : KEEPS_RIGHT;
    }
}

FN void flightOf(Flight* q, Ways* v, Pick* k, const P* p, float aim, int ceiling, __global const int* misses) {
    if (k->slot == NOBODY) flightDraws(q, v, p, aim, ceiling, &k->g, &k->s);
    else {
        __global const int* o = misses + NEAR_INTS * k->slot;
        flightTake(o, q);
        v->walks = o[15];
        v->stops = o[16];
        v->sneaks = o[17];
        v->swims = o[18];
        flightChanged(q, &k->s);
        if (rndInt(&k->s, 4) == 0) q->cap = UNKNOWN;
    }
    q->start = k->start;
}

FN End flies(const World* w, P* p, Pick* k, __global const double* aims, __global const double* topReals, __global const int* linkTop, __global const int* ceilings, __global const int* misses,
        __global uchar* keysOut, __global float* yawsOut) {
    End e;
    e.crossed = UNKNOWN;
    e.ceiled = 0;
    e.kind = NOBODY;
    e.miss = -1.0f;
    e.x = p->x;
    e.z = p->z;
    Spot t = topSpot(aims, k->link);
    float aim = headingTo(&t, p->x, p->z);
    Flight q;
    Ways v;
    flightOf(&q, &v, k, p, aim, ceilings[k->link], misses);
    int n = 0, air = 0, left = UNKNOWN, bumped = 0, dry = p->ground || !p->medium;
    while (e.kind == NOBODY) {
        int keys;
        float yaw = flightSteer(&q, p, &t, aim, n, air, &left, &keys);
        if (v.sneaks && n < q.runs) keys |= SNEAK_;
        if (p->medium & IN_FLUID) keys |= v.swims;
        double by = p->ay, rise = p->my;
        int ground = p->ground;
        e.x = p->x;
        e.z = p->z;
        p->yaw = followYaw(p->yaw, yaw);
        if (keysOut) {
            keysOut[n] = (uchar) keys;
            yawsOut[n] = p->yaw;
        }
        tick(w, p, keys);
        n++;
        if (left != UNKNOWN) left--;
        dry |= !p->medium;
        bumped |= p->colv && !p->ground && rise > 0.0;
        if (e.miss < 0.0f && !ground && by > t.y + 1e-3 && p->ay < t.y + 1e-3) {
            e.miss = awayFrom(&t, e.x, e.z);
            e.crossed = air;
            e.ceiled = bumped;
        }
        air = p->ground ? 0 : air + 1;
        if (v.stops && n > q.runs) e.kind = p->ground ? KIND_GROUND : p->medium ? KIND_HUNG : NOBODY;
        if (n > q.runs && e.kind == NOBODY) {
            if (p->ground && (!ground || (!v.walks && n > q.runs + 1))) e.kind = KIND_GROUND;
            else if (p->medium && dry && !p->ground && n > q.runs + 2) e.kind = KIND_HUNG;
        }
        if (e.kind == NOBODY && ((p->ay < t.y - 6.0 && p->my < 0.0) || p->over || n >= MOST_TICKS)) e.kind = KIND_LOST;
    }
    e.ticks = n;
    if (e.miss < 0.0f) e.miss = awayFrom(&t, p->x, p->z) + 2.0f * fabs((float) (p->ay - t.y));
    return e;
}

FN int topIn(const World* w, __global const int* grid, int x, int y, int z) {
    x -= w->x0;
    y -= w->y0;
    z -= w->z0;
    if (x < 0 || y < 0 || z < 0 || x >= w->sx || y >= w->sy || z >= w->sz) return NOBODY;
    return grid[(y * w->sz + z) * w->sx + x];
}

FN int isAt(const Spot* t, const P* p, const End* e) { return fabs(t->y - p->ay) < 0.01 && isOn(t, e->x, e->z); }

FN int topUnder(const World* w, __global const int* grid, __global const double* topReals, const P* p, const End* e, double x, double z) {
    int y = ifloor(p->ay - 0.001);
    for (int down = 0; down < 2; down++) {
        for (int at = topIn(w, grid, ifloor(x), y - down, ifloor(z)); at != NOBODY; at = grid[at + 1]) {
            Spot t = topSpot(topReals, grid[at]);
            if (isAt(&t, p, e)) return grid[at];
        }
    }
    return NOBODY;
}

FN int landedOn(const World* w, __global const int* grid, __global const double* topReals, const P* p, const End* e, int wanted) {
    if (e->kind != KIND_GROUND) {
        int at = topIn(w, grid + w->sx * w->sy * w->sz, ifloor(p->x), ifloor(p->ay), ifloor(p->z));
        return at == NOBODY ? NOBODY : grid[at];
    }
    Spot t = topSpot(topReals, wanted);
    if (isAt(&t, p, e)) return wanted;
    int top = topUnder(w, grid, topReals, p, e, e->x, e->z);
    for (int i = 0; i < 4 && top == NOBODY; i++) top = topUnder(w, grid, topReals, p, e, e->x + (i & 1 ? 0.3 : -0.3), e->z + (i & 2 ? 0.3 : -0.3));
    return top;
}

FN int looseCell(const World* w, const P* p) { return (((int) rint(p->ay * 4.0) - 4 * w->y0) * w->sz + ifloor(p->z) - w->z0) * w->sx + ifloor(p->x) - w->x0 + 1; }

FN ulong cellOf(const P* p, int top, int loose, int kind) {
    ulong h = (ulong) (((long) loose << 32) + top) * 0x9E3779B97F4A7C15UL;
    h = (h ^ (uint) ifloor(p->x * 4.0)) * 0xBF58476D1CE4E5B9UL;
    h = (h ^ h >> 29 ^ (uint) ifloor(p->z * 4.0)) * 0x94D049BB133111EBUL;
    h = (h ^ h >> 31 ^ (uint) ifloor(p->mx / 0.06)) * 0xBF58476D1CE4E5B9UL;
    h = (h ^ h >> 29 ^ (uint) ifloor(p->mz / 0.06)) * 0x94D049BB133111EBUL;
    int rise = kind != KIND_GROUND || p->my > 0.1 ? ifloor(p->my / 0.1) : 0;
    h = (h ^ h >> 31 ^ (uint) rise) * 0xBF58476D1CE4E5B9UL;
    return h ^ h >> 32;
}

FN float overCell(float v, float cell) { return v - cell * (floor(v / cell) + 0.5f); }

FN int reachIn(const P* p) {
    float mx = (float) p->mx, mz = (float) p->mz, speed = native_sqrt(mx * mx + mz * mz) + 1e-6f, dx = mx / speed, dz = mz / speed;
    float x = (float) (p->x - floor(p->x)), z = (float) (p->z - floor(p->z));
    float at = overCell(x, CELL) * dx + overCell(z, CELL) * dz + REACH_CARRY * (overCell(mx, SPEED_CELL) * dx + overCell(mz, SPEED_CELL) * dz);
    float most = 0.5f * (CELL + REACH_CARRY * SPEED_CELL) * (fabs(dx) + fabs(dz));
    return clamp((int) ((1.0f - (at + most) / (2.0f * most)) * (float) (REACH_LEVELS + 1)), 0, REACH_LEVELS);
}

FN float worthOf(const P* p, int total) { return (float) total - PACE * native_sqrt((float) (p->mx * p->mx + p->mz * p->mz)) - (p->ground ? JUMPY * max((float) p->my, 0.0f) : 0.0f); }

__kernel void fly(WORLD_ARGS, STATE_ARGS, MAP_ARGS, __global const int* starts, __global const int* misses, __global volatile uint* missWins, __global volatile int* crossings, __global volatile int* tags, __global const int* known,
        __global volatile uint* wins, int slots, __global volatile int* counts, __global volatile int* landings, ulong seed, int best) {
    WORLD_INIT
    uint flight = (uint) get_global_id(0);
    Pick k = picks(starts, stTop, tops, linkShare, misses, seed, flight);
    P p;
    loadState(&p, st, stYaw, stBits, stAmp, mostStates, k.start);
    p.medium = stMedium[k.start];
    End e = flies(&w, &p, &k, aims, topReals, linkTop, ceilings, misses, 0, 0);
    if (e.ceiled && e.crossed < ceilings[k.link]) atomic_min(crossings + k.link, e.crossed);
    int top = e.kind == KIND_LOST ? NOBODY : landedOn(&w, grid, topReals, &p, &e, linkTop[k.link]), loose = 0, total = stTick[k.start] + e.ticks;
    if (top == linkTop[k.link]) e.miss = 0.0f;
    if (e.miss < 3.0f) {
        int slot = NEAR_SLOTS * k.link + flight % NEAR_SLOTS, miss = (int) (e.miss * NEAR_GRAINS);
        if (miss <= misses[NEAR_INTS * slot + 19]) atomic_min(missWins + slot, (uint) miss << FLIGHT_BITS | flight);
    }
    if (e.kind == KIND_LOST) return;
    if (top == NOBODY && (e.kind == KIND_GROUND || (p.medium & IN_FLUID))) {
        top = stTop[k.start];
        loose = looseCell(&w, &p);
    }
    if (top == NOBODY) return;
    __global const int* own = tops + TOP_INTS * top;
    if (!loose) {
        atomic_inc(landings + top);
        if (total + own[2] >= best || worthOf(&p, total) >= as_float(own[3])) return;
    } else if (total >= best) return;
    ulong h = cellOf(&p, top, loose, e.kind);
    int tag = (int) (h >> 32) | 1;
    for (int i = 0; i < PROBES; i++) {
        int slot = (int) ((uint) h + i & slots - 1), old = tags[slot];
        if (old == 0) old = atomic_cmpxchg(tags + slot, 0, tag);
        if (old != 0 && old != tag) continue;
        int cost = total << REACH_BITS | reachIn(&p);
        if (cost < known[slot]) atomic_min(wins + slot, (uint) cost << FLIGHT_BITS | flight);
        return;
    }
    atomic_inc(counts + 1);
}

__kernel void fly_gather(__global int* known, __global uint* wins, __global volatile int* counts, __global uint* news, int most) {
    int slot = (int) get_global_id(0);
    uint win = wins[slot];
    if (win == NO_FLIGHT) return;
    wins[slot] = NO_FLIGHT;
    int at = atomic_inc(counts);
    if (at >= most) return;
    news[2 * at] = win;
    news[2 * at + 1] = (uint) slot;
    known[slot] = (int) (win >> FLIGHT_BITS);
}

__kernel void fly_again(WORLD_ARGS, STATE_ARGS, __global int* stTick, __global int* stTop, __global int* stMedium, __global const double* topReals, __global const int* tops, __global const int* linkTop,
        __global const double* aims, __global const float* linkShare, __global const int* ceilings, __global const int* grid, __global const int* starts, __global const int* misses, ulong seed,
        __global const int* wanted, __global uchar* keysOf, __global float* yawsOf, __global int* out) {
    WORLD_INIT
    long i = get_global_id(0);
    uint flight = (uint) wanted[2 * i];
    long to = wanted[2 * i + 1];
    Pick k = picks(starts, stTop, tops, linkShare, misses, seed, flight);
    int start = k.start;
    P p;
    loadState(&p, st, stYaw, stBits, stAmp, mostStates, start);
    p.medium = stMedium[start];
    End e = flies(&w, &p, &k, aims, topReals, linkTop, ceilings, misses, keysOf + to * MOST_TICKS, yawsOf + to * MOST_TICKS);
    int top = e.kind == KIND_LOST ? NOBODY : landedOn(&w, grid, topReals, &p, &e, linkTop[k.link]), loose = 0;
    if (top == NOBODY && (e.kind == KIND_GROUND || (p.medium & IN_FLUID))) {
        top = stTop[start];
        loose = looseCell(&w, &p);
    }
    storeState(&p, st, stBits, mostStates, to);
    stYaw[to] = p.yaw;
    stAmp[to] = p.amp;
    stTick[to] = stTick[start] + e.ticks;
    stTop[to] = top;
    stMedium[to] = p.medium;
    __global int* o = out + NEW_INTS * i;
    o[0] = top; o[1] = e.kind; o[2] = e.ticks; o[3] = start;
    o[4] = as_int((float) p.x); o[5] = as_int((float) p.z); o[6] = as_int((float) p.mx); o[7] = as_int((float) p.my); o[8] = as_int((float) p.mz); o[9] = as_int((float) p.ay); o[10] = as_int(worthOf(&p, stTick[to])); o[11] = loose;
}

__kernel void fly_rows(__global const int* from, __global const uchar* keysOf, __global const float* yawsOf, __global int* rows) {
    long i = get_global_id(0), own = from[i / MOST_TICKS] * (long) MOST_TICKS + i % MOST_TICKS;
    rows[2 * i] = keysOf[own];
    rows[2 * i + 1] = as_int(yawsOf[own]);
}

__kernel void fly_nears(WORLD_ARGS, STATE_ARGS, MAP_ARGS, __global const int* starts, __global const int* misses, __global int* next, __global uint* missWins, ulong seed) {
    WORLD_INIT
    int slot = (int) get_global_id(0);
    uint win = missWins[slot];
    __global int* o = next + NEAR_INTS * slot;
    if (win == NO_FLIGHT) {
        for (int i = 0; i < NEAR_INTS; i++) o[i] = misses[NEAR_INTS * slot + i];
        return;
    }
    missWins[slot] = NO_FLIGHT;
    uint flight = win & ((1u << FLIGHT_BITS) - 1u);
    Pick k = picks(starts, stTop, tops, linkShare, misses, seed, flight);
    P p;
    loadState(&p, st, stYaw, stBits, stAmp, mostStates, k.start);
    p.medium = stMedium[k.start];
    Spot t = topSpot(aims, k.link);
    Flight q;
    Ways v;
    flightOf(&q, &v, &k, &p, headingTo(&t, p.x, p.z), ceilings[k.link], misses);
    k = picks(starts, stTop, tops, linkShare, misses, seed, flight);
    End e = flies(&w, &p, &k, aims, topReals, linkTop, ceilings, misses, 0, 0);
    q.cap = e.crossed;
    flightKeep(o, &q);
    o[15] = v.walks;
    o[16] = v.stops;
    o[17] = v.sneaks;
    o[18] = v.swims;
    o[19] = (int) (win >> FLIGHT_BITS);
}
