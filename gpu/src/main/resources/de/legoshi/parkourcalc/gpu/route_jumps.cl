#define LANES 32
#define ANSWER_INTS (8 + FLIGHT_INTS)
#define LANE_INTS (2 * ANSWER_INTS + FLIGHT_INTS)
#define ROW_INTS (1 + 2 * MOST_TICKS)
#define NEVER (1 << 20)
#define NO_MISS 1.0e9f

FN void answerKeep(__global int* o, const Flight* q, const P* p, int n, float worth) {
    o[0] = n; o[1] = as_int(worth); o[2] = q->start;
    o[3] = as_int((float) p->x); o[4] = as_int((float) p->z); o[5] = as_int((float) p->mx); o[6] = as_int((float) p->mz); o[7] = 1;
    flightKeep(o + 8, q);
}

__kernel void jump_play(WORLD_ARGS, STATE_ARGS, __global const int* heads, __global const int* asks, __global const double* spots, __global int* lanes,
        int turns, ulong seed, float carry, float pace, int late) {
    WORLD_INIT
    long item = get_global_id(0);
    int pair = (int) (item / LANES), lane = (int) (item % LANES);
    __global int* own = lanes + LANE_INTS * item;
    __global int* near = own + 2 * ANSWER_INTS;
    own[0] = NEVER;
    own[ANSWER_INTS] = NEVER;
    int from = asks[2 * pair], count = asks[2 * pair + 1];
    if (count == 0) return;
    __global const double* d = spots + 8 * pair;
    Spot t = spotAt(d);
    float onX = (float) d[5], onZ = (float) d[6];
    ulong s = rndSeed((ulong) pair * LANES + lane, seed);
    int onward = lane & 1, n = 0, air = 0, left = 0, fresh = 1, first = NEVER;
    float aim = 0.0f, nearMiss = NO_MISS, miss = NO_MISS, best = -NO_MISS;
    P p;
    Flight q;
    for (int turn = 0; turn < turns; turn++) {
        if (fresh) {
            int again = nearMiss < NO_MISS && (rnd(&s) & 1);
            if (again) flightTake(near, &q);
            else q.start = heads[from + (count == 1 ? 0 : rndInt(&s, count))];
            loadState(&p, st, stYaw, stBits, stAmp, mostStates, q.start);
            if (again) flightNear(&q, nearMiss, &s);
            else flightNew(&q, p.ground && p.my > 0.1, &s);
            aim = headingTo(&t, p.x, p.z);
            n = 0;
            air = 0;
            left = UNKNOWN;
            miss = NO_MISS;
            fresh = 0;
        }
        if (q.edge) flightRuns(&w, &p, &q, n);
        int keys;
        float yaw = flightSteer(&q, &p, &t, aim, n, air, &left, &keys);
        double bx = p.x, bz = p.z, by = p.ay;
        int ground = p.ground;
        p.yaw = followYaw(p.yaw, yaw);
        tick(&w, &p, keys);
        n++;
        if (left != UNKNOWN) left--;
        air = p.ground ? 0 : air + 1;
        int end = p.ay < t.y - 3.0 && p.my < 0.0 || p.over || n >= MOST_TICKS || n >= first + (onward ? late : -1), won = 0;
        if (by >= t.y && p.ay <= t.y + 1e-9 && !ground) {
            float nx = outside(t.x0, t.x1, bx), nz = outside(t.z0, t.z1, bz);
            miss = min(miss, native_sqrt(nx * nx + nz * nz));
        }
        if (p.ground && (!ground || n > q.runs + 1) && !q.edge) {
            end = 1;
            won = p.ay == t.y && isOn(&t, bx, bz);
        }
        if (!p.ground && p.ay < t.y && p.my < 0.0 && n > q.runs) end = 1;
        if (won) {
            float worth = onX * (float) (p.x - t.x0) + onZ * (float) (p.z - t.z0) + carry * (onX * (float) p.mx + onZ * (float) p.mz) - pace * (float) n;
            if (n < first) {
                first = n;
                answerKeep(own, &q, &p, n, worth);
            }
            if (!onward || worth > best || nearMiss > 0.0f) flightKeep(near, &q);
            if (worth > best) {
                best = worth;
                answerKeep(own + ANSWER_INTS, &q, &p, n, worth);
            }
            nearMiss = 0.0f;
            fresh = 1;
        } else if (end) {
            if (miss < nearMiss) {
                nearMiss = miss;
                flightKeep(near, &q);
            }
            fresh = 1;
        }
    }
}

__kernel void jump_pick(__global const int* lanes, __global int* answers) {
    long pair = get_global_id(0);
    __global const int* own = lanes + (long) LANES * LANE_INTS * pair;
    for (int kind = 0; kind < 2; kind++) {
        int pick = 0;
        for (int lane = 1; lane < LANES; lane++) {
            __global const int* a = own + LANE_INTS * lane + ANSWER_INTS * kind;
            __global const int* b = own + LANE_INTS * pick + ANSWER_INTS * kind;
            if (a[0] == NEVER) continue;
            int sooner = a[0] < b[0], better = as_float(a[1]) > as_float(b[1]);
            if (b[0] == NEVER || (kind ? better : sooner || (a[0] == b[0] && better))) pick = lane;
        }
        __global int* o = answers + ANSWER_INTS * (2 * pair + kind);
        for (int i = 0; i < ANSWER_INTS; i++) o[i] = own[LANE_INTS * pick + ANSWER_INTS * kind + i];
    }
}

__kernel void jump_rows(WORLD_ARGS, STATE_ARGS, __global const double* spots, __global const int* flights, __global int* rows) {
    WORLD_INIT
    long i = get_global_id(0);
    __global const int* f = flights + (4 + FLIGHT_INTS) * i;
    Spot t = spotAt(spots + 8 * f[0]);
    int size = f[1], to = f[2], keeps = f[3], air = 0, left = UNKNOWN;
    Flight q;
    flightTake(f + 4, &q);
    P p;
    loadState(&p, st, stYaw, stBits, stAmp, mostStates, q.start);
    float aim = headingTo(&t, p.x, p.z);
    double bx = p.x, bz = p.z;
    __global int* o = rows + ROW_INTS * i;
    for (int n = 0; n < size; n++) {
        int keys;
        float yaw = flightSteer(&q, &p, &t, aim, n, air, &left, &keys);
        bx = p.x;
        bz = p.z;
        p.yaw = followYaw(p.yaw, yaw);
        if (keeps) {
            o[1 + n] = keys;
            o[1 + MOST_TICKS + n] = as_int(p.yaw);
        }
        tick(&w, &p, keys);
        if (left != UNKNOWN) left--;
        air = p.ground ? 0 : air + 1;
    }
    int right = p.ground && p.ay == t.y && isOn(&t, bx, bz);
    if (keeps) o[0] = right;
    if (to >= 0) {
        storeState(&p, st, stBits, mostStates, to);
        stYaw[to] = p.yaw;
        stAmp[to] = right ? p.amp : -1;
    }
}
