#define MOST_TICKS 60
#define FLIGHT_INTS 15
#define UNKNOWN 1000
#define KEEPS_ON 65
#define KEEPS_LEFT 69
#define KEEPS_RIGHT 73
#define DEGREES 57.29578f

#define STATE_ARGS __global double* st, __global float* stYaw, __global int* stBits, __global int* stAmp, int mostStates

typedef struct { double x0, x1, z0, z1, y; } Spot;
typedef struct { int start, runs, before, after, jump, bent, side, rests; float run, off, turn, share, px, pz; int edge, cap; float far; } Flight;

FN Spot spotAt(__global const double* d) { Spot t; t.x0 = d[0]; t.x1 = d[1]; t.z0 = d[2]; t.z1 = d[3]; t.y = d[4]; return t; }
FN float spreads(ulong* s) { float u = 1.0f - rndFloat(s); return native_sqrt(-2.0f * native_log(u)) * native_cos(6.2831853f * rndFloat(s)); }
FN int keysBefore(ulong* s) { int k = rndInt(s, 8); return k < 4 ? KEEPS_ON : k == 4 ? KEEPS_LEFT : k == 5 ? KEEPS_RIGHT : k == 6 ? 0 : 2; }
FN int keysAfter(ulong* s) { return rnd(s) & 1 ? rnd(s) & 1 ? KEEPS_LEFT : KEEPS_RIGHT : KEEPS_ON; }
FN float leanOf(int keys) { return keys == KEEPS_LEFT ? 45.0f : keys == KEEPS_RIGHT ? -45.0f : 0.0f; }
FN float outside(double lo, double hi, double v) { return v < lo ? (float) (lo - v) : v > hi ? (float) (hi - v) : 0.0f; }
FN float headingTo(const Spot* t, double x, double z) { return atan2((float) (x - 0.5 * (t->x0 + t->x1)), (float) (0.5 * (t->z0 + t->z1) - z)) * DEGREES; }

FN int movesUntil(float height, float rise) {
    float y = 0.0f;
    int n = 0;
    for (; n < MOST_TICKS; n++) {
        y += rise;
        if (rise <= 0.0f && y <= height + 1e-6f) return n;
        rise = (rise - 0.08f) * 0.98f;
    }
    return n;
}

FN void flightNew(Flight* q, int up, ulong* s) {
    q->edge = !up && rndInt(s, 100) < 40;
    q->cap = UNKNOWN;
    q->far = 0.5f + 1.5f * rndFloat(s);
    q->runs = up ? (rndInt(s, 4) ? 0 : rndInt(s, 3)) : rndInt(s, 3) ? rndInt(s, 4) : rndInt(s, 13);
    q->jump = up ? rndInt(s, 8) == 0 : rndInt(s, 6) != 0;
    q->before = keysBefore(s);
    q->after = keysAfter(s);
    q->bent = rndInt(s, 100) < 33 ? rndInt(s, 9) : 0;
    q->side = rnd(s) & 1 ? 1 : -1;
    q->rests = rndInt(s, 3) == 0;
    q->run = 20.0f * spreads(s) + (rndInt(s, 6) ? 0.0f : 180.0f) + leanOf(q->before);
    q->off = 15.0f * spreads(s);
    q->turn = 50.0f * spreads(s);
    q->share = 1.1f * rndFloat(s);
    q->px = 0.05f + 0.9f * rndFloat(s);
    q->pz = 0.05f + 0.9f * rndFloat(s);
}

FN void flightNear(Flight* q, float miss, ulong* s) {
    float step = min(0.2f + miss, 1.5f) * rndFloat(s);
    uint c = rnd(s);
    if (c & 1) q->run += 12.0f * step * spreads(s);
    if (c & 2) q->off += 12.0f * step * spreads(s);
    if (c & 4) q->turn += 25.0f * step * spreads(s);
    if (c & 8) {
        q->px = clamp(q->px + 0.4f * step * spreads(s), 0.01f, 0.99f);
        q->pz = clamp(q->pz + 0.4f * step * spreads(s), 0.01f, 0.99f);
    }
    if (c & 16) q->share = 1.1f * rndFloat(s);
    int k = (int) (c >> 8 & 15u);
    if (k == 0 && q->runs > 0) q->runs--;
    if (k == 1) q->runs++;
    if (k == 2) q->before = keysBefore(s);
    if (k == 3 && q->bent > 0) q->bent--;
    if (k == 4) q->bent++;
    if (k == 5) q->side = -q->side;
    if (k == 6) q->rests = !q->rests;
    if (k == 7) q->after = keysAfter(s);
    q->edge = 0;
}

FN void flightKeep(__global int* o, const Flight* q) {
    o[0] = q->start; o[1] = q->runs; o[2] = q->before; o[3] = q->after; o[4] = q->jump; o[5] = q->bent; o[6] = q->side; o[7] = q->rests;
    o[8] = as_int(q->run); o[9] = as_int(q->off); o[10] = as_int(q->turn); o[11] = as_int(q->share); o[12] = as_int(q->px); o[13] = as_int(q->pz); o[14] = q->cap;
}

FN void flightTake(__global const int* o, Flight* q) {
    q->start = o[0]; q->runs = o[1]; q->before = o[2]; q->after = o[3]; q->jump = o[4]; q->bent = o[5]; q->side = o[6]; q->rests = o[7];
    q->run = as_float(o[8]); q->off = as_float(o[9]); q->turn = as_float(o[10]); q->share = as_float(o[11]); q->px = as_float(o[12]); q->pz = as_float(o[13]);
    q->cap = o[14];
    q->edge = 0; q->far = 0.0f;
}

FN float flightSteer(const Flight* q, const P* p, const Spot* t, float aim, int n, int air, int* left, int* keys) {
    *keys = n < q->runs ? q->before : n == q->runs && q->jump ? KEEPS_ON | JUMP_ : q->after;
    if (n < q->runs) return aim + q->run;
    if (n == q->runs && p->ground) return aim + q->off + (q->jump ? 0.0f : leanOf(q->after));
    if (air < q->bent) return aim + q->turn + leanOf(q->after);
    float dx = (float) (t->x0 - p->x) + q->px * (float) (t->x1 - t->x0), dz = (float) (t->z0 - p->z) + q->pz * (float) (t->z1 - t->z0), part = 2.0f;
    if (!p->ground) {
        if (*left == UNKNOWN || p->colv) *left = min(movesUntil((float) (t->y - p->ay), (float) p->my), q->cap - air);
        float f = (float) max(*left, 0), lead = (1.0f - native_exp2(f * -0.13606155f)) * 11.111111f;
        float push = (q->after == KEEPS_ON ? 0.28311111f : 0.28888889f) * (f - 0.91f * lead);
        dx -= lead * (float) p->mx;
        dz -= lead * (float) p->mz;
        part = native_sqrt(dx * dx + dz * dz) / (push + 1e-6f);
    }
    float yaw = atan2(-dx, dz) * DEGREES + leanOf(q->after);
    if (part < 1.0f) {
        if (!q->rests) yaw += (float) q->side * q->share * DEGREES * native_sqrt(max(2.0f - 2.0f * part, 0.0f)) * (1.0f + 0.08f * (1.0f - part));
        else if (part < 0.8f) *keys = 0;
    }
    return yaw;
}

FN int isOn(const Spot* t, double x, double z) { return x > t->x0 && x < t->x1 && z > t->z0 && z < t->z1; }

FN int isFloorAhead(const World* w, const P* p, float far) {
    double ox = far * p->mx, oz = far * p->mz;
    return boxed(wholeWorld(w), p->ax + ox, p->ay - 0.01, p->az + oz, p->bx + ox, p->ay, p->bz + oz);
}

FN void flightRuns(const World* w, const P* p, Flight* q, int n) {
    q->edge = n < 14 && !(p->ground && !isFloorAhead(w, p, q->far));
    q->runs = q->edge ? n + 1 : n;
}

__kernel void states_put(__global const double* reals, __global const float* yaw, __global const int* bits, __global const int* amp, __global const int* to, int count, STATE_ARGS) {
    long i = get_global_id(0);
    long own = to[i], n = count, m = mostStates;
    for (int f = 0; f < 12; f++) st[f * m + own] = reals[f * n + i];
    stYaw[own] = yaw[i];
    stBits[own] = bits[i];
    stAmp[own] = amp[i];
}
