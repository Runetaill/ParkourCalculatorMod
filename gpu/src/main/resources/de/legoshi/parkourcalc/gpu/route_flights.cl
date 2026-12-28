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
#define NEW_INTS 11
#define NOBODY (-1)
#define NO_FLIGHT 0xffffffffu
#define FLIGHT_BITS 24
#define PROBES 8

#define MAP_ARGS __global const int* stTick, __global const int* stTop, __global const double* topReals, __global const int* tops, __global const int* linkTop, \
    __global const double* aims, __global const float* linkShare, __global const int* ceilings, __global const int* grid

typedef struct { int kind, ticks, link, crossed; } End;
typedef struct { int walks, stops, sneaks, swims; } Ways;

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
    q->before = KEEPS_ON;
    q->after = rndInt(s, 3) ? KEEPS_ON : rnd(s) & 1 ? KEEPS_LEFT : KEEPS_RIGHT;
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

FN End flies(const World* w, P* p, __global const double* aims, __global const int* tops, __global const float* linkShare, __global const int* ceilings, int top, ulong seed, uint flight, __global uchar* keysOut, __global float* yawsOut) {
    ulong g = rndSeed((ulong) (flight / LANES), seed), s = rndSeed((ulong) flight, seed ^ 0x5bd1e995UL);
    End e;
    e.link = linkOf(tops, linkShare, top, &g);
    e.crossed = UNKNOWN;
    e.kind = NOBODY;
    Spot t = topSpot(aims, e.link);
    float aim = headingTo(&t, p->x, p->z);
    Flight q;
    Ways v;
    flightDraws(&q, &v, p, aim, ceilings[e.link], &g, &s);
    int n = 0, air = 0, left = UNKNOWN, bumped = 0;
    while (e.kind == NOBODY) {
        int keys;
        float yaw = flightSteer(&q, p, &t, aim, n, air, &left, &keys);
        if (v.sneaks && n < q.runs) keys |= SNEAK_;
        if (p->medium & IN_FLUID) keys |= v.swims;
        double by = p->ay, rise = p->my;
        int ground = p->ground;
        p->yaw = followYaw(p->yaw, yaw);
        if (keysOut) {
            keysOut[n] = (uchar) keys;
            yawsOut[n] = p->yaw;
        }
        tick(w, p, keys);
        n++;
        if (left != UNKNOWN) left--;
        bumped |= p->colv && !p->ground && rise > 0.0;
        if (bumped && !ground && by >= t.y && p->ay <= t.y + 1e-9) e.crossed = min(e.crossed, air);
        air = p->ground ? 0 : air + 1;
        if (v.stops && n > q.runs) e.kind = p->ground ? KIND_GROUND : p->medium ? KIND_HUNG : NOBODY;
        if (n > q.runs && e.kind == NOBODY) {
            if (p->ground && (!ground || (!v.walks && n > q.runs + 1))) e.kind = KIND_GROUND;
            else if (p->medium && !p->ground && n > q.runs + 2) e.kind = KIND_HUNG;
        }
        if (e.kind == NOBODY && ((p->ay < t.y - 6.0 && p->my < 0.0) || p->over || n >= MOST_TICKS)) e.kind = KIND_LOST;
    }
    e.ticks = n;
    return e;
}

FN int topIn(const World* w, __global const int* grid, int x, int y, int z) {
    x -= w->x0;
    y -= w->y0;
    z -= w->z0;
    if (x < 0 || y < 0 || z < 0 || x >= w->sx || y >= w->sy || z >= w->sz) return NOBODY;
    return grid[(y * w->sz + z) * w->sx + x];
}

FN int topUnder(const World* w, __global const int* grid, __global const double* topReals, const P* p, double x, double z) {
    int y = ifloor(p->ay - 0.001);
    for (int down = 0; down < 2; down++) {
        int top = topIn(w, grid, ifloor(x), y - down, ifloor(z));
        if (top == NOBODY) continue;
        Spot t = topSpot(topReals, top);
        if (t.y == p->ay && p->x > t.x0 && p->x < t.x1 && p->z > t.z0 && p->z < t.z1) return top;
    }
    return NOBODY;
}

FN int landedOn(const World* w, __global const int* grid, __global const double* topReals, const P* p, int kind, int wanted) {
    if (kind != KIND_GROUND) return topIn(w, grid, ifloor(p->x), ifloor(p->ay), ifloor(p->z));
    Spot t = topSpot(topReals, wanted);
    if (t.y == p->ay && isOn(&t, p->x, p->z)) return wanted;
    int top = topUnder(w, grid, topReals, p, p->x, p->z);
    for (int i = 0; i < 4 && top == NOBODY; i++) top = topUnder(w, grid, topReals, p, i & 1 ? p->bx : p->ax, i & 2 ? p->bz : p->az);
    return top;
}

FN ulong cellOf(const P* p, int top, int kind) {
    ulong h = (ulong) top * 0x9E3779B97F4A7C15UL;
    h = (h ^ (uint) ifloor(p->x * 4.0)) * 0xBF58476D1CE4E5B9UL;
    h = (h ^ h >> 29 ^ (uint) ifloor(p->z * 4.0)) * 0x94D049BB133111EBUL;
    h = (h ^ h >> 31 ^ (uint) ifloor(p->mx / 0.06)) * 0xBF58476D1CE4E5B9UL;
    h = (h ^ h >> 29 ^ (uint) ifloor(p->mz / 0.06)) * 0x94D049BB133111EBUL;
    int rise = kind != KIND_GROUND || p->my > 0.1 ? ifloor(p->my / 0.1) : 0;
    h = (h ^ h >> 31 ^ (uint) rise) * 0xBF58476D1CE4E5B9UL;
    return h ^ h >> 32;
}

FN float worthOf(const P* p, int total) { return (float) total - PACE * native_sqrt((float) (p->mx * p->mx + p->mz * p->mz)) - (p->ground ? JUMPY * max((float) p->my, 0.0f) : 0.0f); }

__kernel void fly(WORLD_ARGS, STATE_ARGS, MAP_ARGS, __global const int* starts, __global volatile int* crossings, __global volatile int* tags, __global const int* known,
        __global volatile uint* wins, int slots, __global volatile int* counts, __global volatile int* landings, ulong seed, int best) {
    WORLD_INIT
    uint flight = (uint) get_global_id(0);
    int start = starts[flight / LANES];
    P p;
    loadState(&p, st, stYaw, stBits, stAmp, mostStates, start);
    End e = flies(&w, &p, aims, tops, linkShare, ceilings, stTop[start], seed, flight, 0, 0);
    if (e.crossed < ceilings[e.link]) atomic_min(crossings + e.link, e.crossed);
    if (e.kind == KIND_LOST) return;
    int top = landedOn(&w, grid, topReals, &p, e.kind, linkTop[e.link]);
    if (top == NOBODY) return;
    __global const int* own = tops + TOP_INTS * top;
    int total = stTick[start] + e.ticks;
    atomic_inc(landings + top);
    if (total + own[2] >= best || worthOf(&p, total) >= as_float(own[3])) return;
    ulong h = cellOf(&p, top, e.kind);
    int tag = (int) (h >> 32) | 1;
    for (int i = 0; i < PROBES; i++) {
        int slot = (int) ((uint) h + i & slots - 1), old = tags[slot];
        if (old == 0) old = atomic_cmpxchg(tags + slot, 0, tag);
        if (old != 0 && old != tag) continue;
        if (total < known[slot]) atomic_min(wins + slot, (uint) total << FLIGHT_BITS | flight);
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
    news[at] = win;
    known[slot] = (int) (win >> FLIGHT_BITS);
}

__kernel void fly_again(WORLD_ARGS, STATE_ARGS, __global int* stTick, __global int* stTop, __global const double* topReals, __global const int* tops, __global const int* linkTop,
        __global const double* aims, __global const float* linkShare, __global const int* ceilings, __global const int* grid, __global const int* starts, ulong seed,
        __global const int* wanted, __global uchar* keysOf, __global float* yawsOf, __global int* out) {
    WORLD_INIT
    long i = get_global_id(0);
    uint flight = (uint) wanted[2 * i];
    long to = wanted[2 * i + 1];
    int start = starts[flight / LANES];
    P p;
    loadState(&p, st, stYaw, stBits, stAmp, mostStates, start);
    End e = flies(&w, &p, aims, tops, linkShare, ceilings, stTop[start], seed, flight, keysOf + to * MOST_TICKS, yawsOf + to * MOST_TICKS);
    int top = e.kind == KIND_LOST ? NOBODY : landedOn(&w, grid, topReals, &p, e.kind, linkTop[e.link]);
    storeState(&p, st, stBits, mostStates, to);
    stYaw[to] = p.yaw;
    stAmp[to] = p.amp;
    stTick[to] = stTick[start] + e.ticks;
    stTop[to] = top;
    __global int* o = out + NEW_INTS * i;
    o[0] = top; o[1] = e.kind; o[2] = e.ticks; o[3] = start;
    o[4] = as_int((float) p.x); o[5] = as_int((float) p.z); o[6] = as_int((float) p.mx); o[7] = as_int((float) p.my); o[8] = as_int((float) p.mz); o[9] = as_int((float) p.ay); o[10] = as_int(worthOf(&p, stTick[to]));
}

__kernel void fly_rows(__global const int* from, __global const uchar* keysOf, __global const float* yawsOf, __global int* rows) {
    long i = get_global_id(0), own = from[i / MOST_TICKS] * (long) MOST_TICKS + i % MOST_TICKS;
    rows[2 * i] = keysOf[own];
    rows[2 * i + 1] = as_int(yawsOf[own]);
}
