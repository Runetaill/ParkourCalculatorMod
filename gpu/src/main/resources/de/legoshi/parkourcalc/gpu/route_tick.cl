#pragma OPENCL EXTENSION cl_khr_fp64 : enable
#pragma OPENCL FP_CONTRACT OFF
#define GLOBAL __global
#define FN static inline
#define DSQRT(v) sqrt(v)
#define FSQRT(v) sqrt(v)
#define DBITS(v) as_long(v)

typedef double real;
#define OX 0
#define OY 0
#define OZ 0

#define K_LADDER 1
#define K_WEB 2
#define K_SOUL 4
#define K_SLIME 8
#define K_WATER 16
#define K_LAVA 32
#define K_BLOCKS 64
#define K_SOLID 128
#define K_FENCE 256
#define K_AIR 512
#define K_ICE 1024
#define N_BOXED 2048
#define K_HATCH 2048
#define K_BED 4096
#define K_SIDE 8192
#define K_RUNGS (1 << 25)
#define N_HATCH 8
#ifdef LATER
#define SPEED_CUT 0.003
#define SNEAK_PROBE ((real) 0.6F)
#define CLIMB_NEAR (K_LADDER | N_HATCH)
#else
#define SPEED_CUT 0.005
#define SNEAK_PROBE 1.0
#define CLIMB_NEAR K_LADDER
#endif

#define W_ 1
#define S_ 2
#define A_ 4
#define D_ 8
#define JUMP_ 16
#define SNEAK_ 32
#define SPRINT_ 64

#define F_GROUND 1
#define F_COLH 2
#define F_WATER 4
#define F_WEB 8
#define F_SPRINT 16
#define F_SNEAK 32
#define F_PSNEAK 64
#define F_PFWD 128
#define SH_TOGGLE 8
#define SH_LEFT 12
#define SH_JUMP 22
#define F_JMF (1 << 26)
#define F_COLV (1 << 27)
#define F_OVER (1 << 28)
#define F_LOW (1 << 30)

#define MAXB 40

typedef struct {
    int x0, y0, z0, sx, sy, sz, wide;
    GLOBAL const ushort* cells;
    GLOBAL const ushort* near;
    GLOBAL const int* kflags;
    GLOBAL const int* kmeta;
    GLOBAL const float* kslip;
    GLOBAL const int* kbox;
    GLOBAL const double* boxes;
    GLOBAL const float* sine;
    GLOBAL const float* speed;
} World;

typedef struct {
    real x, z;
    real ax, ay, az, bx, by, bz;
    real mx, my, mz;
    float yaw;
    int ground, colh, colv, water, web, sprint, sneak, psneak, pfwd, toggle, left, jump, jmf, medium, over, low;
    int amp;
} P;

typedef struct { int n, x, y, z; uint b[MAXB]; } Boxes;

FN real dabs(real v) { return v < 0.0 ? -v : v; }

#ifdef LEAN
#define SIGN64 (-9223372036854775807L - 1L)
FN long dkey(real v) { long b = DBITS(v); return b < 0 ? SIGN64 - b : b; }
#define LT(a, b) (dkey(a) < dkey(b))
#define LE(a, b) (dkey(a) <= dkey(b))
#define NE(a, b) (dkey(a) != dkey(b))
#define NEG(a) (dkey(a) < 0)
#define POS(a) (dkey(a) > 0)
#define NONZERO(a) (dkey(a) != 0)
#define ABSLT(a, b) ((DBITS(a) & 0x7fffffffffffffffL) < DBITS(b))
FN int ifloor(real v) {
    long b = DBITS(v);
    int e = (int) (b >> 52 & 0x7ffL) - 1023;
    if (e < 0) return b < 0 && b != SIGN64 ? -1 : 0;
    long m = (b & 0xfffffffffffffL) | 0x10000000000000L;
    int s = 52 - e;
    int i = (int) (m >> s);
    return b < 0 ? -i - ((m & ((1L << s) - 1L)) != 0) : i;
}
#else
#define LT(a, b) ((a) < (b))
#define LE(a, b) ((a) <= (b))
#define NE(a, b) ((a) != (b))
#define NEG(a) ((a) < 0.0)
#define POS(a) ((a) > 0.0)
#define NONZERO(a) ((a) != 0.0)
#define ABSLT(a, b) (dabs(a) < (b))
FN int ifloor(real v) {
    int i = (int) v;
    return v < (real) i ? i - 1 : i;
}
#endif

#ifdef NATIVE_F32
FN float fdivide(float a, float b) { return a / b; }
FN float froot(float a) { return FSQRT(a); }
#else
FN float fdivide(float a, float b) { return (float) ((real) a / (real) b); }
FN float froot(float a) { return (float) DSQRT((real) a); }
#endif

FN int iceil(real v) { return -ifloor(-v); }

#ifdef LATER
#define FLUID_END(v) iceil(v)
#else
#define FLUID_END(v) ifloor((v) + 1.0)
#endif

FN int cellAt(const World* w, int x, int y, int z) {
    int dx = x - w->x0, dy = y - w->y0, dz = z - w->z0;
    if (dx < 0 || dy < 0 || dz < 0 || dx >= w->sx || dy >= w->sy || dz >= w->sz) return 0;
    return w->cells[(dy * w->sz + dz) * w->sx + dx];
}

FN int flagsAt(const World* w, int x, int y, int z) { return w->kflags[cellAt(w, x, y, z)]; }

FN int nearAt(const World* w, int x, int y, int z) {
    int dx = x - w->x0, dy = y - w->y0, dz = z - w->z0;
    if (dx < 0 || dy < 0 || dz < 0 || dx >= w->sx || dy >= w->sy || dz >= w->sz) return -1;
    return w->near[(dy * w->sz + dz) * w->sx + dx];
}

FN float sinRad(const World* w, float rad) { return w->sine[(int) (rad * 10430.378F) & 65535]; }
FN float cosRad(const World* w, float rad) { return w->sine[(int) (rad * 10430.378F + 16384.0F) & 65535]; }

#ifdef LATER
#define WIDE_OFF(w) (!(w)->wide)
#define WIDE_TOP int top = l; if (w->wide) { int onX = x == i || x == j - 1, onZ = z == i1 || z == j1 - 1; if (onX && onZ) continue; if (onX || onZ) top = l - 1; }
#else
#define WIDE_OFF(w) 1
#define WIDE_TOP int top = l;
#endif

FN void gather(const World* w, Boxes* out, real ax, real ay, real az, real bx, real by, real bz) {
    int i = ifloor(ax), j = ifloor(bx + 1.0);
    int k = ifloor(ay), l = ifloor(by + 1.0);
    int i1 = ifloor(az), j1 = ifloor(bz + 1.0);
#ifdef LATER
    if (w->wide) { i--; i1--; j = iceil(bx) + 1; j1 = iceil(bz) + 1; l = iceil(by) + 1; }
#endif
    out->n = 0;
    out->x = i; out->y = k - 1; out->z = i1;
    if (j - i <= 3 && l - k <= 5 && j1 - i1 <= 3 && WIDE_OFF(w) && (nearAt(w, i, k, i1) & N_BOXED) == 0) return;
    for (int x = i; x < j; x++) {
        for (int z = i1; z < j1; z++) {
            WIDE_TOP
            for (int y = k - 1; y < top; y++) {
                int kb = w->kbox[cellAt(w, x, y, z)];
                int n = kb & 255;
                int first = kb >> 8;
                for (int q = 0; q < n; q++) {
                    GLOBAL const double* b = w->boxes + (first + q) * 6;
                    if (LT(ax, (real) x + (real) b[3]) && LT((real) x + (real) b[0], bx) && LT(ay, (real) y + (real) b[4]) && LT((real) y + (real) b[1], by)
                            && LT(az, (real) z + (real) b[5]) && LT((real) z + (real) b[2], bz)) {
                        if (out->n < MAXB && x - i < 8 && z - i1 < 8 && y - k + 1 < 64) {
                            out->b[out->n] = (uint) (first + q) << 12 | (uint) (x - i) << 9 | (uint) (z - i1) << 6 | (uint) (y - k + 1);
                        }
                        out->n++;
                    }
                }
            }
        }
    }
}

#define UNPACK(o) \
    uint u = o->b[q]; \
    GLOBAL const double* r = w->boxes + (u >> 12) * 6; \
    real cx = (real) (o->x + (int) (u >> 9 & 7)), cz = (real) (o->z + (int) (u >> 6 & 7)), cy = (real) (o->y + (int) (u & 63)); \
    real x0 = cx + (real) r[0], y0 = cy + (real) r[1], z0 = cz + (real) r[2], x1 = cx + (real) r[3], y1 = cy + (real) r[4], z1 = cz + (real) r[5];

FN real yOff(const World* w, const Boxes* o, real ax, real ay, real az, real bx, real by, real bz, real d) {
    int n = o->n < MAXB ? o->n : MAXB;
    for (int q = 0; q < n; q++) {
        UNPACK(o)
        if (LT(x0, bx) && LT(ax, x1) && LT(z0, bz) && LT(az, z1)) {
            if (POS(d) && LE(by, y0)) { real e = y0 - by; if (LT(e, d)) d = e; }
            else if (NEG(d) && LE(y1, ay)) { real e = y1 - ay; if (LT(d, e)) d = e; }
        }
    }
    return d;
}

FN real xOff(const World* w, const Boxes* o, real ax, real ay, real az, real bx, real by, real bz, real d) {
    int n = o->n < MAXB ? o->n : MAXB;
    for (int q = 0; q < n; q++) {
        UNPACK(o)
        if (LT(y0, by) && LT(ay, y1) && LT(z0, bz) && LT(az, z1)) {
            if (POS(d) && LE(bx, x0)) { real e = x0 - bx; if (LT(e, d)) d = e; }
            else if (NEG(d) && LE(x1, ax)) { real e = x1 - ax; if (LT(d, e)) d = e; }
        }
    }
    return d;
}

FN real zOff(const World* w, const Boxes* o, real ax, real ay, real az, real bx, real by, real bz, real d) {
    int n = o->n < MAXB ? o->n : MAXB;
    for (int q = 0; q < n; q++) {
        UNPACK(o)
        if (LT(x0, bx) && LT(ax, x1) && LT(y0, by) && LT(ay, y1)) {
            if (POS(d) && LE(bz, z0)) { real e = z0 - bz; if (LT(e, d)) d = e; }
            else if (NEG(d) && LE(z1, az)) { real e = z1 - az; if (LT(d, e)) d = e; }
        }
    }
    return d;
}

FN int freeOfBoxes(const World* w, real ax, real ay, real az, real bx, real by, real bz) {
    int i = ifloor(ax), j = ifloor(bx + 1.0);
    int k = ifloor(ay), l = ifloor(by + 1.0);
    int i1 = ifloor(az), j1 = ifloor(bz + 1.0);
#ifdef LATER
    if (w->wide) { i--; i1--; j = iceil(bx) + 1; j1 = iceil(bz) + 1; l = iceil(by) + 1; }
#endif
    if (j - i <= 3 && l - k <= 5 && j1 - i1 <= 3 && WIDE_OFF(w) && (nearAt(w, i, k, i1) & N_BOXED) == 0) return 1;
    for (int x = i; x < j; x++) {
        for (int z = i1; z < j1; z++) {
            WIDE_TOP
            for (int y = k - 1; y < top; y++) {
                int kb = w->kbox[cellAt(w, x, y, z)];
                int n = kb & 255;
                int first = kb >> 8;
                for (int q = 0; q < n; q++) {
                    GLOBAL const double* b = w->boxes + (first + q) * 6;
                    if (LT(ax, (real) x + (real) b[3]) && LT((real) x + (real) b[0], bx) && LT(ay, (real) y + (real) b[4]) && LT((real) y + (real) b[1], by)
                            && LT(az, (real) z + (real) b[5]) && LT((real) z + (real) b[2], bz)) return 0;
                }
            }
        }
    }
    return 1;
}

FN int decayAt(const World* w, int x, int y, int z, int material) {
    int c = cellAt(w, x, y, z);
    if (!(w->kflags[c] & material)) return -1;
    return w->kmeta[c] >= 8 ? 0 : w->kmeta[c];
}

FN int sideSolid(const World* w, int x, int y, int z, int material) {
    int f = flagsAt(w, x, y, z);
    if (f & material) return 0;
#ifdef LATER
    return (f & K_SIDE) != 0;
#endif
    if (f & K_ICE) return 0;
    return (f & K_SOLID) != 0;
}

FN void flowVector(const World* w, int x, int y, int z, int material, real* o) {
    real vx = 0.0, vy = 0.0, vz = 0.0;
    int decay = decayAt(w, x, y, z, material);
    for (int s = 0; s < 4; s++) {
        int hx = s == 1 ? 1 : (s == 3 ? -1 : 0);
        int hz = s == 0 ? -1 : (s == 2 ? 1 : 0);
        int nx = x + hx, nz = z + hz;
        int j = decayAt(w, nx, y, nz, material);
        if (j < 0) {
            if (!(flagsAt(w, nx, y, nz) & K_BLOCKS)) {
                j = decayAt(w, nx, y - 1, nz, material);
                if (j >= 0) {
                    int m = j - (decay - 8);
                    vx += (real) (hx * m);
                    vz += (real) (hz * m);
                }
            }
        } else {
            int m = j - decay;
            vx += (real) (hx * m);
            vz += (real) (hz * m);
        }
    }
    if (w->kmeta[cellAt(w, x, y, z)] >= 8) {
        for (int s = 0; s < 4; s++) {
            int hx = s == 1 ? 1 : (s == 3 ? -1 : 0);
            int hz = s == 0 ? -1 : (s == 2 ? 1 : 0);
            int nx = x + hx, nz = z + hz;
            if (sideSolid(w, nx, y, nz, material) || sideSolid(w, nx, y + 1, nz, material)) {
                real n = (real) (float) DSQRT(vx * vx + vy * vy + vz * vz);
                if (n < 1.0E-4) { vx = 0.0; vy = 0.0; vz = 0.0; }
                else { vx /= n; vy /= n; vz /= n; }
                vy += -6.0;
                break;
            }
        }
    }
    real n = (real) (float) DSQRT(vx * vx + vy * vy + vz * vz);
    if (n < 1.0E-4) { o[0] = 0.0; o[1] = 0.0; o[2] = 0.0; }
    else { o[0] = vx / n; o[1] = vy / n; o[2] = vz / n; }
}

FN void waterMove(const World* w, P* p) {
    real ax = p->ax + 0.001, ay = p->ay + 0.4000000059604645 + 0.001, az = p->az + 0.001;
    real bx = p->bx - 0.001, by = p->by + -0.4000000059604645 - 0.001, bz = p->bz - 0.001;
    int i = ifloor(ax), j = FLUID_END(bx), k = ifloor(ay), l = FLUID_END(by), i1 = ifloor(az), j1 = FLUID_END(bz);
    int found = 0;
    real vx = 0.0, vy = 0.0, vz = 0.0;
    for (int x = i; x < j; x++) {
        for (int y = k; y < l; y++) {
            for (int z = i1; z < j1; z++) {
                int c = cellAt(w, x, y, z);
                if (!(w->kflags[c] & K_WATER)) continue;
                int meta = w->kmeta[c];
                if (meta >= 8) meta = 0;
                real d0 = (real) ((float) (y + 1) - fdivide((float) (meta + 1), 9.0F));
                if ((real) l >= d0) {
                    real f[3];
                    found = 1;
                    flowVector(w, x, y, z, K_WATER, f);
                    vx += f[0]; vy += f[1]; vz += f[2];
                }
            }
        }
    }
    real n = (real) (float) DSQRT(vx * vx + vy * vy + vz * vz);
    if (n > 0.0 && n >= 1.0E-4) {
        p->mx += vx / n * 0.014;
        p->my += vy / n * 0.014;
        p->mz += vz / n * 0.014;
    }
    p->water = found;
}

FN int inLava(const World* w, const P* p) {
    int i = ifloor(p->ax - -0.10000000149011612), j = FLUID_END(p->bx + -0.10000000149011612);
    int k = ifloor(p->ay - -0.4000000059604645), l = FLUID_END(p->by + -0.4000000059604645);
    int i1 = ifloor(p->az - -0.10000000149011612), j1 = FLUID_END(p->bz + -0.10000000149011612);
    for (int x = i; x < j; x++)
        for (int y = k; y < l; y++)
            for (int z = i1; z < j1; z++)
                if (flagsAt(w, x, y, z) & K_LAVA) return 1;
    return 0;
}

FN int offsetFree(const World* w, const P* p, real x, real y, real z) {
    real ax = p->ax + x, ay = p->ay + y, az = p->az + z, bx = p->bx + x, by = p->by + y, bz = p->bz + z;
    if (!freeOfBoxes(w, ax, ay, az, bx, by, bz)) return 0;
#ifdef LATER
    int i = ifloor(ax), j = iceil(bx) - 1, k = ifloor(ay), l = iceil(by) - 1, i1 = ifloor(az), j1 = iceil(bz) - 1;
#else
    int i = ifloor(ax), j = ifloor(bx), k = ifloor(ay), l = ifloor(by), i1 = ifloor(az), j1 = ifloor(bz);
#endif
    for (int X = i; X <= j; X++)
        for (int Y = k; Y <= l; Y++)
            for (int Z = i1; Z <= j1; Z++)
                if (flagsAt(w, X, Y, Z) & (K_WATER | K_LAVA)) return 0;
    return 1;
}

FN int onLadder(const World* w, const P* p) {
#ifdef LATER
    int x = ifloor(p->x), y = ifloor(p->ay), z = ifloor(p->z), c = cellAt(w, x, y, z), f = w->kflags[c];
    if (f & K_LADDER) return 1;
    if (!(f & K_HATCH)) return 0;
    int under = cellAt(w, x, y - 1, z);
    return (w->kflags[under] & K_RUNGS) && w->kmeta[under] == (w->kmeta[c] & 3) + 2;
#else
    return (flagsAt(w, ifloor(p->x), ifloor(p->ay), ifloor(p->z)) & K_LADDER) != 0;
#endif
}

FN real sneakStep(real v) {
    if (v < 0.05 && v >= -0.05) return 0.0;
    return v > 0.0 ? v - 0.05 : v + 0.05;
}

FN int moveEntity(const World* w, P* p, int* soul) {
    real x = p->mx, y = p->my, z = p->mz;
    Boxes o;
    if (p->web) {
        p->web = 0;
        x *= 0.25; y *= 0.05000000074505806; z *= 0.25;
        p->mx = 0.0; p->my = 0.0; p->mz = 0.0;
    }
    real d3 = x, d4 = y, d5 = z;
    int edge = p->ground && p->sneak;
    if (edge) {
        while (NONZERO(x) && freeOfBoxes(w, p->ax + x, p->ay - SNEAK_PROBE, p->az, p->bx + x, p->by - SNEAK_PROBE, p->bz)) { x = sneakStep(x); d3 = x; }
        while (NONZERO(z) && freeOfBoxes(w, p->ax, p->ay - SNEAK_PROBE, p->az + z, p->bx, p->by - SNEAK_PROBE, p->bz + z)) { z = sneakStep(z); d5 = z; }
        while (NONZERO(x) && NONZERO(z) && freeOfBoxes(w, p->ax + x, p->ay - SNEAK_PROBE, p->az + z, p->bx + x, p->by - SNEAK_PROBE, p->bz + z)) {
            x = sneakStep(x); d3 = x;
            z = sneakStep(z); d5 = z;
        }
    }
    real oax = p->ax, oay = p->ay, oaz = p->az, obx = p->bx, oby = p->by, obz = p->bz;
    gather(w, &o, NEG(x) ? oax + x : oax, NEG(y) ? oay + y : oay, NEG(z) ? oaz + z : oaz,
            POS(x) ? obx + x : obx, POS(y) ? oby + y : oby, POS(z) ? obz + z : obz);
    if (o.n > MAXB) p->over = 1;
    real ax = oax, ay = oay, az = oaz, bx = obx, by = oby, bz = obz;
    if (o.n > 0) y = yOff(w, &o, ax, ay, az, bx, by, bz, y);
    ay += y; by += y;
    int canStep = p->ground || (NE(d4, y) && NEG(d4));
    if (o.n > 0) x = xOff(w, &o, ax, ay, az, bx, by, bz, x);
    ax += x; bx += x;
    if (o.n > 0) z = zOff(w, &o, ax, ay, az, bx, by, bz, z);
    az += z; bz += z;
    if (canStep && (NE(d3, x) || NE(d5, z))) {
        real d11 = x, d7 = y, d8 = z;
        real sax = ax, say = ay, saz = az, sbx = bx, sby = by, sbz = bz;
        const real step = (real) 0.6F;
        real eax = d3 < 0.0 ? oax + d3 : oax, ebx = d3 > 0.0 ? obx + d3 : obx;
        real eaz = d5 < 0.0 ? oaz + d5 : oaz, ebz = d5 > 0.0 ? obz + d5 : obz;
        gather(w, &o, eax, oay, eaz, ebx, oby + step, ebz);
        if (o.n > MAXB) p->over = 1;
        real aax = oax, aay = oay, aaz = oaz, abx = obx, aby = oby, abz = obz;
        real d9 = yOff(w, &o, eax, aay, eaz, ebx, aby, ebz, step);
        aay += d9; aby += d9;
        real d15 = xOff(w, &o, aax, aay, aaz, abx, aby, abz, d3);
        aax += d15; abx += d15;
        real d16 = zOff(w, &o, aax, aay, aaz, abx, aby, abz, d5);
        aaz += d16; abz += d16;
        real bax = oax, bay = oay, baz = oaz, bbx = obx, bby = oby, bbz = obz;
        real d17 = yOff(w, &o, bax, bay, baz, bbx, bby, bbz, step);
        bay += d17; bby += d17;
        real d18 = xOff(w, &o, bax, bay, baz, bbx, bby, bbz, d3);
        bax += d18; bbx += d18;
        real d19 = zOff(w, &o, bax, bay, baz, bbx, bby, bbz, d5);
        baz += d19; bbz += d19;
        real d20 = d15 * d15 + d16 * d16;
        real d10 = d18 * d18 + d19 * d19;
        if (d20 > d10) {
            x = d15; z = d16; y = -d9;
            ax = aax; ay = aay; az = aaz; bx = abx; by = aby; bz = abz;
        } else {
            x = d18; z = d19; y = -d17;
            ax = bax; ay = bay; az = baz; bx = bbx; by = bby; bz = bbz;
        }
        y = yOff(w, &o, ax, ay, az, bx, by, bz, y);
        ay += y; by += y;
        if (d11 * d11 + d8 * d8 >= x * x + z * z) {
            x = d11; y = d7; z = d8;
            ax = sax; ay = say; az = saz; bx = sbx; by = sby; bz = sbz;
        }
    }
    p->ax = ax; p->ay = ay; p->az = az; p->bx = bx; p->by = by; p->bz = bz;
    p->x = (ax + bx) * 0.5;
    p->z = (az + bz) * 0.5;
    int stopX = NE(d3, x), stopY = NE(d4, y), stopZ = NE(d5, z);
    p->colh = stopX || stopZ;
    p->colv = stopY;
    p->ground = stopY && NEG(d4);
    int below = K_AIR;
    if (p->colv) {
        int cx = ifloor(p->x), cy = ifloor(ay - 0.20000000298023224), cz = ifloor(p->z);
        below = flagsAt(w, cx, cy, cz);
        if (below & K_AIR) {
            int under = flagsAt(w, cx, cy - 1, cz);
            if (under & K_FENCE) below = under;
        }
    }
    int near = nearAt(w, ifloor(ax), ifloor(ay), ifloor(az));
    if ((near & K_WATER) && !p->water) waterMove(w, p);
    if (stopX) p->mx = 0.0;
    if (stopZ) p->mz = 0.0;
    if (stopY) {
        if ((below & K_SLIME) && !p->sneak) {
            if (p->my < 0.0) p->my = -p->my;
#ifdef LATER
        } else if ((below & K_BED) && !p->sneak) {
            if (p->my < 0.0) p->my = -p->my * 0.6600000262260437;
#endif
        } else {
            p->my = 0.0;
        }
    }
    if (!edge && p->ground && (below & K_SLIME)) {
        if (dabs(p->my) < 0.1 && !p->sneak) {
            real d = 0.4 + dabs(p->my) * 0.2;
            p->mx *= d;
            p->mz *= d;
        }
    }
    *soul = 0;
    if (near & (K_WEB | K_SOUL)) {
        int X0 = ifloor(ax + 0.001), Y0 = ifloor(ay + 0.001), Z0 = ifloor(az + 0.001);
        int X1 = ifloor(bx - 0.001), Y1 = ifloor(by - 0.001), Z1 = ifloor(bz - 0.001);
        for (int X = X0; X <= X1; X++)
            for (int Y = Y0; Y <= Y1; Y++)
                for (int Z = Z0; Z <= Z1; Z++) {
                    int f = flagsAt(w, X, Y, Z);
                    if (f & K_WEB) p->web = 1;
                    else if (f & K_SOUL) { *soul = 1; p->mx *= 0.4; p->mz *= 0.4; }
                }
    }
    return near;
}

FN void moveFlying(const World* w, P* p, float strafe, float forward, float friction) {
    float f = strafe * strafe + forward * forward;
    if (f >= 1.0E-4F) {
        f = froot(f);
        if (f < 1.0F) f = 1.0F;
        f = fdivide(friction, f);
        strafe = strafe * f;
        forward = forward * f;
#ifdef LATER
        float rad = p->yaw * 0.017453292F;
#else
        float rad = fdivide(p->yaw * 3.14159265358979323846F, 180.0F);
#endif
        float f1 = sinRad(w, rad), f2 = cosRad(w, rad);
        float u = strafe * f2, v = forward * f1, s = forward * f2, t = strafe * f1;
        p->mx += (real) (u - v);
        p->mz += (real) (s + t);
    }
}

FN void tick(const World* w, P* p, int keys) {
    int near = nearAt(w, ifloor(p->ax), ifloor(p->ay), ifloor(p->az));
    if (!(near & K_WATER)) p->water = 0;
    else waterMove(w, p);

    int toggle = p->toggle > 0 ? p->toggle - 1 : 0;
#ifdef LATER
    int left = 0;
#else
    int left = p->left;
#endif
    int sprinting = p->sprint;
    if (left > 0) {
        left--;
        if (left == 0) sprinting = 0;
    }
    int sneak = (keys & SNEAK_) != 0, sprintKey = (keys & SPRINT_) != 0;
    float forward = (float) (((keys & W_) != 0) - ((keys & S_) != 0));
    float strafe = (float) (((keys & A_) != 0) - ((keys & D_) != 0));
    if (sneak) { forward *= 0.3F; strafe *= 0.3F; }
    int fwd = forward >= 0.8F;
    if (p->ground && !p->psneak && !p->pfwd && fwd && !sprinting) {
        if (toggle <= 0 && !sprintKey) toggle = 7;
        else { sprinting = 1; left = 600; }
    }
    if (!sprinting && fwd && sprintKey) { sprinting = 1; left = 600; }
    if (sprinting && (!fwd || p->colh)) { sprinting = 0; left = 0; }
#ifdef LATER
    left = 0;
#endif
    p->psneak = sneak; p->pfwd = fwd; p->toggle = toggle; p->left = left; p->sprint = sprinting; p->sneak = sneak;

    if (p->jump > 0) p->jump--;
    if (ABSLT(p->mx, SPEED_CUT)) p->mx = 0.0;
    if (ABSLT(p->my, SPEED_CUT)) p->my = 0.0;
    if (ABSLT(p->mz, SPEED_CUT)) p->mz = 0.0;
    int lava = (near & K_LAVA) && inLava(w, p);
    if (keys & JUMP_) {
        if (p->water || lava) {
            p->my += 0.03999999910593033;
        } else if (p->ground && p->jump == 0) {
            p->my = (real) 0.42F;
            int boost = p->amp >> 16 & 255;
            if (boost > 0) p->my += (real) ((float) boost * 0.1F);
            if (sprinting) {
                float f = p->yaw * 0.017453292F;
                float a = sinRad(w, f) * 0.2F, b = cosRad(w, f) * 0.2F;
                p->mx -= (real) a;
                p->mz += (real) b;
            }
            p->jump = 10;
        }
    } else {
        p->jump = 0;
    }
    strafe = strafe * 0.98F;
    forward = forward * 0.98F;
    int ladder = (near & CLIMB_NEAR) && onLadder(w, p);
    int medium = (p->web ? 1 : 0) | (p->water ? 2 : 0) | (lava ? 4 : 0) | (ladder ? 8 : 0);
    int soul = 0;
    if (!p->water && !lava) {
        float f4 = 0.91F, f5;
        if (p->ground) {
            f4 = w->kslip[cellAt(w, ifloor(p->x), ifloor(p->ay) - 1, ifloor(p->z))] * 0.91F;
            float cube = f4 * f4;
            cube = cube * f4;
            int sp = p->amp & 255, sl = p->amp >> 8 & 255;
            if (sp > 15) sp = 15;
            if (sl > 15) sl = 15;
            f5 = w->speed[(sprinting * 16 + sp) * 16 + sl] * fdivide(0.16277136F, cube);
        } else {
            f5 = p->jmf ? w->speed[512] : 0.02F;
        }
        moveFlying(w, p, strafe, forward, f5);
        if (ladder) {
            const real c = (real) 0.15F;
            p->mx = LT(p->mx, -c) ? -c : (LT(c, p->mx) ? c : p->mx);
            p->mz = LT(p->mz, -c) ? -c : (LT(c, p->mz) ? c : p->mz);
            if (LT(p->my, -0.15)) p->my = -0.15;
            if (p->sneak && NEG(p->my)) p->my = 0.0;
        }
        int after = moveEntity(w, p, &soul);
        if (p->colh && (after & CLIMB_NEAR) && onLadder(w, p)) p->my = 0.2;
        p->my -= 0.08;
        p->my *= 0.9800000190734863;
        p->mx *= (real) f4;
        p->mz *= (real) f4;
    } else {
        real y0 = p->ay;
        int wet = p->water;
        moveFlying(w, p, strafe, forward, 0.02F);
        moveEntity(w, p, &soul);
        if (wet) {
            p->mx *= (real) 0.8F;
            p->my *= 0.800000011920929;
            p->mz *= (real) 0.8F;
        } else {
            p->mx *= 0.5;
            p->my *= 0.5;
            p->mz *= 0.5;
        }
        p->my -= 0.02;
        if (p->colh && offsetFree(w, p, p->mx, p->my + 0.6000000238418579 - p->ay + y0, p->mz)) p->my = 0.30000001192092896;
    }
    p->medium = medium | (soul ? 16 : 0);
    p->jmf = p->sprint;
#ifdef LATER
    if (p->low != p->sneak) {
        real bx = p->ax + (real) 0.6F, by = p->ay + (p->sneak ? (real) 1.65F : (real) 1.8F), bz = p->az + (real) 0.6F;
        if (freeOfBoxes(w, p->ax, p->ay, p->az, bx, by, bz)) { p->bx = bx; p->by = by; p->bz = bz; p->low = p->sneak; }
    }
#endif
}

FN void unpackBits(P* p, int b) {
    p->ground = (b & F_GROUND) != 0; p->colh = (b & F_COLH) != 0; p->water = (b & F_WATER) != 0; p->web = (b & F_WEB) != 0;
    p->sprint = (b & F_SPRINT) != 0; p->sneak = (b & F_SNEAK) != 0; p->psneak = (b & F_PSNEAK) != 0; p->pfwd = (b & F_PFWD) != 0;
    p->toggle = b >> SH_TOGGLE & 15; p->left = b >> SH_LEFT & 1023; p->jump = b >> SH_JUMP & 15;
    p->jmf = (b & F_JMF) != 0; p->colv = (b & F_COLV) != 0; p->over = 0; p->medium = 0; p->low = (b & F_LOW) != 0;
}

FN int packBits(const P* p) {
    return (p->ground ? F_GROUND : 0) | (p->colh ? F_COLH : 0) | (p->water ? F_WATER : 0) | (p->web ? F_WEB : 0)
            | (p->sprint ? F_SPRINT : 0) | (p->sneak ? F_SNEAK : 0) | (p->psneak ? F_PSNEAK : 0) | (p->pfwd ? F_PFWD : 0)
            | p->toggle << SH_TOGGLE | p->left << SH_LEFT | p->jump << SH_JUMP
            | (p->jmf ? F_JMF : 0) | (p->colv ? F_COLV : 0) | (p->over ? F_OVER : 0) | (p->low ? F_LOW : 0);
}

FN void loadState(P* p, GLOBAL const double* d, GLOBAL const float* yaw, GLOBAL const int* bits, GLOBAL const int* amp, long n, long i) {
    p->x = d[i]; p->z = d[n + i];
    p->ax = d[2 * n + i]; p->ay = d[3 * n + i]; p->az = d[4 * n + i];
    p->bx = d[5 * n + i]; p->by = d[6 * n + i]; p->bz = d[7 * n + i];
    p->mx = d[8 * n + i]; p->my = d[9 * n + i]; p->mz = d[10 * n + i];
    p->yaw = yaw[i];
    p->amp = amp[i];
    unpackBits(p, bits[i]);
}

FN void storeState(const P* p, GLOBAL double* d, GLOBAL int* bits, long n, long i) {
    d[i] = p->x; d[n + i] = p->z;
    d[2 * n + i] = p->ax; d[3 * n + i] = p->ay; d[4 * n + i] = p->az;
    d[5 * n + i] = p->bx; d[6 * n + i] = p->by; d[7 * n + i] = p->bz;
    d[8 * n + i] = p->mx; d[9 * n + i] = p->my; d[10 * n + i] = p->mz;
    bits[i] = packBits(p);
}

#ifdef LATER
#define WIDE_INIT w.wide = dims[6];
#else
#define WIDE_INIT w.wide = 0;
#endif
#define WORLD_ARGS __global const int* dims, __global const ushort* cells, __global const ushort* nears, __global const int* kflags, \
    __global const int* kmeta, __global const float* kslip, __global const int* kbox, __global const double* boxes, \
    __global const float* sine, __global const float* speed
#define WORLD_INIT World w; w.x0 = dims[0] - (int) OX; w.y0 = dims[1] - (int) OY; w.z0 = dims[2] - (int) OZ; w.sx = dims[3]; w.sy = dims[4]; w.sz = dims[5]; WIDE_INIT \
    w.cells = cells; w.near = nears; w.kflags = kflags; w.kmeta = kmeta; w.kslip = kslip; w.kbox = kbox; w.boxes = boxes; \
    w.sine = sine; w.speed = speed;

__kernel void tick_one(WORLD_ARGS, __global const double* in, __global const float* yaw, __global const int* bits, __global const int* amp,
        __global const int* keys, __global double* out, __global int* outBits, __global int* outMedium, int n) {
    WORLD_INIT
    long i = get_global_id(0);
    if (i >= n) return;
    P p;
    loadState(&p, in, yaw, bits, amp, n, i);
    tick(&w, &p, keys[i]);
    storeState(&p, out, outBits, n, i);
    outMedium[i] = p.medium;
}

FN float followYaw(float facing, float target) {
    float turn = target - facing;
    double t = (double) turn;
    if (!(turn >= -180.0F && turn <= 180.0F)) {
        t = (double) target - (double) facing;
        double size = t < 0.0 ? -t : t;
        if (size < 540.0) t = t > 0.0 ? t - 360.0 : -(size - 360.0);
        else t = remainder(t, 360.0);
    }
    return (float) ((double) facing + t);
}
