#define MOST_TICKS 60
#define FLIGHT_INTS 17
#define UNKNOWN 1000
#define KEEPS_ON 65
#define KEEPS_LEFT 69
#define KEEPS_RIGHT 73
#define DEGREES 57.29578f

#define STATE_ARGS __global double* st, __global float* stYaw, __global int* stBits, __global int* stAmp, int mostStates

typedef struct { double x0, x1, z0, z1, y, tall; } Spot;
typedef struct { int start, runs, before, after, jump, bent, side, rests; float run, off, turn, share, px, pz; int cap, hops; float hop; } Flight;

FN ulong rndSeed(ulong a, ulong b) { ulong h = (a + 0x9E3779B97F4A7C15UL) * 0xBF58476D1CE4E5B9UL ^ (b + 0x94D049BB133111EBUL) * 0x9E3779B97F4A7C15UL; h ^= h >> 30; h *= 0xBF58476D1CE4E5B9UL; h ^= h >> 27; h *= 0x94D049BB133111EBUL; return h ^ h >> 31; }
FN uint rnd(ulong* s) { *s += 0x9E3779B97F4A7C15UL; ulong z = *s; z = (z ^ z >> 30) * 0xBF58476D1CE4E5B9UL; z = (z ^ z >> 27) * 0x94D049BB133111EBUL; return (uint) (z >> 32); }
FN int rndInt(ulong* s, int n) { return (int) mul_hi(rnd(s), (uint) n); }
FN float rndFloat(ulong* s) { return (float) (rnd(s) >> 8) * 5.9604645e-8f; }
FN Spot spotAt(__global const double* d) { Spot t; t.x0 = d[0]; t.x1 = d[1]; t.z0 = d[2]; t.z1 = d[3]; t.y = d[4]; t.tall = d[5]; return t; }
FN float spreads(ulong* s) { float u = 1.0f - rndFloat(s); return native_sqrt(-2.0f * native_log(u)) * native_cos(6.2831853f * rndFloat(s)); }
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

FN void flightKeep(__global int* o, const Flight* q) {
    o[0] = q->start; o[1] = q->runs; o[2] = q->before; o[3] = q->after; o[4] = q->jump; o[5] = q->bent; o[6] = q->side; o[7] = q->rests;
    o[8] = as_int(q->run); o[9] = as_int(q->off); o[10] = as_int(q->turn); o[11] = as_int(q->share); o[12] = as_int(q->px); o[13] = as_int(q->pz); o[14] = q->cap; o[15] = q->hops; o[16] = as_int(q->hop);
}

FN void flightTake(__global const int* o, Flight* q) {
    q->start = o[0]; q->runs = o[1]; q->before = o[2]; q->after = o[3]; q->jump = o[4]; q->bent = o[5]; q->side = o[6]; q->rests = o[7];
    q->run = as_float(o[8]); q->off = as_float(o[9]); q->turn = as_float(o[10]); q->share = as_float(o[11]); q->px = as_float(o[12]); q->pz = as_float(o[13]);
    q->cap = o[14]; q->hops = o[15]; q->hop = as_float(o[16]);
}

FN float flightSteer(const Flight* q, const P* p, const Spot* t, float aim, int n, int air, int* left, int* keys) {
    *keys = n < q->runs ? q->before : n == q->runs && q->jump ? KEEPS_ON | JUMP_ : q->after;
    if (n < q->runs) return aim + q->run;
    if (n == q->runs && p->ground) return aim + q->off + (q->jump ? 0.0f : leanOf(q->after));
    if (air < q->bent) return aim + q->turn + leanOf(q->after);
    float dx = (float) (t->x0 - p->x) + q->px * (float) (t->x1 - t->x0), dz = (float) (t->z0 - p->z) + q->pz * (float) (t->z1 - t->z0), part = 2.0f;
    if (!p->ground) {
        if (*left == UNKNOWN || p->colv) *left = min(movesUntil((float) (t->y + 0.9 * t->tall - p->ay), (float) p->my), q->cap - air);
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

__kernel void states_put(__global const double* reals, __global const float* yaw, __global const int* bits, __global const int* amp, __global const int* to, int count, STATE_ARGS) {
    long i = get_global_id(0);
    long own = to[i], n = count, m = mostStates;
    for (int f = 0; f < 12; f++) st[f * m + own] = reals[f * n + i];
    stYaw[own] = yaw[i];
    stBits[own] = bits[i];
    stAmp[own] = amp[i];
}
