#define RUN_ (W_ | SPRINT_)
#ifndef CAP
#define CAP 8
#endif

FN float turnsTo(float facing, float target) {
    float turn = target - facing;
    return turn >= -180.0f && turn <= 180.0f ? facing + turn : followYaw(facing, target);
}
#define LANDS 24
#ifndef FREE
#define FREE 0.3f
#endif
#ifndef WARM
#define WARM 0.1f
#endif
#ifndef PER
#define PER 2
#endif
#ifndef ASK
#define ASK 1.0f
#endif
#ifndef CAP
#define CAP 24
#endif
#ifndef BENDS
#define BENDS 2
#endif
#ifndef MATES
#define MATES 0.5f
#endif
#ifndef BETTER
#define BETTER 0.7f
#endif
#ifndef STUCK
#define STUCK 120
#endif

typedef struct { int kind, at, end, held; float turn, last; } Change;

FN int heldKeys(ulong* s) {
    int k = rndInt(s, 10);
    return k < 6 ? RUN_ : (k == 6 ? W_ : (k == 7 ? 0 : (k == 8 ? S_ : RUN_ | A_)));
}
FN float turnOf(ulong* s) {
    uint r = rnd(s);
    int e = (int) (r & 1023u) * 10 >> 10;
    float u = (float) (r >> 11) * 4.76837158203125e-7f;
    float size = u * (float) (1 << e) * 0.125f;
    return r & 1024u ? size : -size;
}
FN int least(int a, int b) { return a < b ? a : b; }

FN Change changeAt(ulong* s, int at, int size) {
    Change c;
    int k = rndInt(s, 16);
    c.at = at; c.end = at + 1; c.held = 0; c.last = 0.0f; c.turn = turnOf(s);
    if (k < 4) { c.kind = 0; }
    else if (k < 7) { c.kind = 0; c.end = least(size, at + 1 + rndInt(s, 12)); }
    else if (k < 9) { c.kind = 1; c.end = least(size, at + 3 + rndInt(s, 18)); }
    else if (k < 11) { c.kind = 2; c.end = least(size, at + 1 + rndInt(s, 6)); c.held = heldKeys(s); }
    else if (k < 12) { c.kind = 3; }
    else if (k < 13) { c.kind = 4; }
    else if (k < 14) { c.kind = 5; }
    else if (k < 15) { c.kind = 6; c.end = least(size, at + 2 + rndInt(s, 8)); }
    else { c.kind = 7; c.end = least(size, at + 2 + rndInt(s, 10)); c.held = rndInt(s, 3) > 0; }
    return c;
}

FN int from_(const Change* c, int i, int size) {
    if (c->kind == 4) return i > c->at ? i - 1 : i;
    if (c->kind == 5) return i >= c->at && i + 1 < size ? i + 1 : i;
    return i;
}
FN void changes_(const Change* c, int i, int* key, float* yaw) {
    if (i < c->at || i >= c->end) return;
    if (c->kind == 0) *yaw += c->turn;
    else if (c->kind == 1) *yaw += c->turn * (1.0f - (float) (i - c->at) / (float) (c->end - c->at));
    else if (c->kind == 2) *key = c->held | (*key & JUMP_);
    else if (c->kind == 3) *key ^= JUMP_;
    else if (c->kind == 6) {
        *key = (*key & JUMP_) | RUN_;
        *yaw = c->turn + (c->last - c->turn) * (float) (i - c->at) / (float) (c->end - 1 - c->at > 0 ? c->end - 1 - c->at : 1);
    } else if (c->kind == 7) {
        if ((*key & (JUMP_ | W_)) == W_ && ((*key & A_) != 0) != c->held) { *key ^= A_; *yaw += c->held ? 45.0f : -45.0f; }
    }
}

FN float fabs_(float v) { return v < 0.0f ? -v : v; }

FN float landsOff(const P* p, __global const double* st, long states, int s, int ended, int own, __global const double* g, float* o, float* along) {
    float high = ended ? 0.0f : fabs_((float) (p->ay - st[3 * states + s])) + (p->ground ? 0.0f : 0.3f);
    along[0] = 0.0f; along[1] = 0.0f;
    if (own) {
        o[0] = 0.0f; o[1] = 0.0f;
        o[2] = p->x < g[0] ? (float) (p->x - g[0]) : (p->x > g[1] ? (float) (p->x - g[1]) : 0.0f);
        o[3] = p->z < g[2] ? (float) (p->z - g[2]) : (p->z > g[3] ? (float) (p->z - g[3]) : 0.0f);
    } else {
        float mx = (float) st[8 * states + s], mz = (float) st[10 * states + s];
        float px = (float) (p->x - st[s]), pz = (float) (p->z - st[states + s]);
        float ox = px + 7.0f * ((float) p->mx - mx), oz = pz + 7.0f * ((float) p->mz - mz);
        float speed = froot(mx * mx + mz * mz);
        if (speed > 0.02f) {
            mx = fdivide(mx, speed); mz = fdivide(mz, speed);
            float ahead = ox * mx + oz * mz;
            float less = ahead > 0.1f ? 0.1f : (ahead > 0.0f ? ahead : 0.0f);
            ox -= less * mx; oz -= less * mz;
            if (less > 0.0f && less < 0.1f) { along[0] = mx; along[1] = mz; }
        }
        o[0] = ox; o[1] = oz; o[2] = 0.5f * px; o[3] = 0.5f * pz;
    }
    float off = froot(o[0] * o[0] + o[1] * o[1] + o[2] * o[2] + o[3] * o[3]) + high;
    return off < 3.9f ? off : 3.9f;
}

FN void bends(const World* w, const uchar* key, const float* yaw, const float* dx, const float* dz, const float* mx, const float* mz, float startX, float startZ, int end,
        const float* off, const float* along, int own, float* by) {
    const float degree = 0.017453292f;
    double m[4][5];
    for (int a = 0; a < 4; a++) { for (int b = 0; b < 5; b++) m[a][b] = 0.0; m[a][a] = 1.0e-7; m[a][4] = off[a]; }
    float turn[4];
    for (int pass = 0; pass < 2; pass++) {
        float onX = 0.0f, onZ = 0.0f, openX = 1.0f, openZ = 1.0f, lastX = 1.0f, lastZ = 1.0f;
        for (int i = end - 1; i >= 0; i--) {
            float x = dx[i], z = dz[i];
            int freeX = mx[i] != 0.0f && fabs_(x) > 1.0e-7f, freeZ = mz[i] != 0.0f && fabs_(z) > 1.0e-7f;
            float keptX = !freeX || (i + 1 < end && fabs_(mx[i]) < 0.005f) ? 0.0f : mx[i] / x;
            float keptZ = !freeZ || (i + 1 < end && fabs_(mz[i]) < 0.005f) ? 0.0f : mz[i] / z;
            float nextX = openX, nextZ = openZ;
            if (!freeX) openX = 0.0f;
            if (!freeZ) openZ = 0.0f;
            onX = freeX ? nextX + keptX * onX : 0.0f;
            onZ = freeZ ? nextZ + keptZ * onZ : 0.0f;
            lastX *= keptX; lastZ *= keptZ;
            float fx = i > 0 ? mx[i - 1] : startX, fz = i > 0 ? mz[i - 1] : startZ;
            if (fabs_(fx) < 0.005f) fx = 0.0f;
            if (fabs_(fz) < 0.005f) fz = 0.0f;
            float pushX = freeX ? x - fx : 0.0f, pushZ = freeZ ? z - fz : 0.0f;
            if (freeX != freeZ) {
                float sn = sinRad(w, yaw[i] * degree), cs = cosRad(w, yaw[i] * degree);
                float fw = (float) (((key[i] & W_) != 0) - ((key[i] & S_) != 0)), sf = (float) (((key[i] & A_) != 0) - ((key[i] & D_) != 0));
                float hx = sf * cs - fw * sn, hz = fw * cs + sf * sn;
                if (freeX) pushZ = fabs_(hx) < 0.1f ? 0.0f : pushX * hz / hx;
                else pushX = fabs_(hz) < 0.1f ? 0.0f : pushZ * hx / hz;
            }
            float one[4];
            float px = -pushZ * degree * onX, pz = pushX * degree * onZ;
            if (own) { one[0] = 0.0f; one[1] = 0.0f; one[2] = off[2] != 0.0f ? px : 0.0f; one[3] = off[3] != 0.0f ? pz : 0.0f; }
            else {
                one[0] = px - 7.0f * pushZ * degree * lastX;
                one[1] = pz + 7.0f * pushX * degree * lastZ;
                float most = one[0] * along[0] + one[1] * along[1];
                one[0] -= most * along[0]; one[1] -= most * along[1];
                one[2] = 0.5f * px; one[3] = 0.5f * pz;
            }
            if (pass == 0) {
                for (int a = 0; a < 4; a++) for (int b = 0; b < 4; b++) m[a][b] += (double) (one[a] * one[b]);
            } else by[i] = one[0] * turn[0] + one[1] * turn[1] + one[2] * turn[2] + one[3] * turn[3];
        }
        if (pass == 0) {
            for (int a = 0; a < 4; a++) for (int b = a + 1; b < 4; b++) {
                double f = m[b][a] / m[a][a];
                for (int q = a; q < 5; q++) m[b][q] -= f * m[a][q];
            }
            for (int a = 3; a >= 0; a--) {
                double v = m[a][4];
                for (int b = a + 1; b < 4; b++) v -= m[a][b] * m[b][4];
                m[a][4] = v / m[a][a];
                turn[a] = (float) m[a][4];
            }
        }
    }
}
