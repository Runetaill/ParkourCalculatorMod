#pragma OPENCL EXTENSION cl_khr_fp64 : enable
#pragma OPENCL FP_CONTRACT OFF
#define GLOBAL __global
#define FN static inline
#ifndef RARE
#define RARE static __attribute__((noinline))
#endif
#define DBITS(v) as_long(v)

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
#define K_HATCH 2048
#define K_BED 4096
#define K_SIDE 8192
#define K_RUNGS (1 << 25)
#ifdef LATER
#define SPEED_CUT 0.003
#define SNEAK_PROBE ((double) 0.6F)
#define NCLIMB (NLADDER | NHATCH)
#define K_SPRING (K_SLIME | K_BED)
#define OUT_OF_CELL(w, n) ((w)->wide || (around(n) & NOVER))
#define FLUID_END(v) iceil(v)
#define LAST_CELL(v) (iceil(v) - 1)
#else
#define SPEED_CUT 0.005
#define SNEAK_PROBE 1.0
#define NCLIMB NLADDER
#define K_SPRING K_SLIME
#define OUT_OF_CELL(w, n) (around(n) & NOVER)
#define FLUID_END(v) ifloor((v) + 1.0)
#define LAST_CELL(v) ifloor(v)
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
#define F_SLOWF (1 << 12)

#define SIGN64 (-9223372036854775807L - 1L)
#define MANT 0xfffffffffffffL
#define IMPL 0x10000000000000L

#define CELLS54 0x3fffffffffffffUL
#define LAYERS54 0x0000201008040201UL
#define NLADDER (1 << 22)
#define NWEB (1 << 23)
#define NSOUL (1 << 24)
#define NWATER (1 << 25)
#define NLAVA (1 << 26)
#define NSLIME (1 << 27)
#define NSLIP (1 << 28)
#define NOVER (1 << 29)
#define NHATCH (1 << 30)
#define NTALL (1u << 31)

typedef struct {
    int x0, y0, z0, sx, sy, sz;
    GLOBAL const ushort* cells;
    GLOBAL const ulong2* near;
    GLOBAL const int* kflags;
    GLOBAL const int* kmeta;
    GLOBAL const float* kslip;
    GLOBAL const ulong* kinds;
    GLOBAL const float* sine;
    GLOBAL const float* speed;
#ifdef LATER
    int wide;
#endif
} World;

typedef struct {
    int x0, y0, z0, sx, sy, sz;
    GLOBAL const ushort* cells;
    GLOBAL const int* kflags;
    GLOBAL const int* kmeta;
} WorldR;

typedef struct {
    double x, z;
    double ax, ay, az, bx, by, bz;
    double mx, my, mz;
    float yaw;
    int ground, colh, colv, water, web, sprint, sneak, psneak, pfwd, toggle, left, jump, jmf, medium, over, low;
    int amp;
    int lx, ly, lz, hx, hy, hz;
    int seen, odd;
    ulong2 near;
#ifdef CROUCH
    int stand, known, gx, gy, gz, eyes, slides, crossed, slowf;
    float fall, ms, mf;
    double depth;
#endif
} P;

FN WorldR rareWorld(const World* w) {
    WorldR r;
    r.x0 = w->x0; r.y0 = w->y0; r.z0 = w->z0; r.sx = w->sx; r.sy = w->sy; r.sz = w->sz;
    r.cells = w->cells; r.kflags = w->kflags; r.kmeta = w->kmeta;
    return r;
}

FN World wholeWorld(const World* w) {
    World r;
    r.x0 = w->x0; r.y0 = w->y0; r.z0 = w->z0; r.sx = w->sx; r.sy = w->sy; r.sz = w->sz;
    r.cells = w->cells; r.near = w->near; r.kflags = w->kflags; r.kmeta = w->kmeta; r.kslip = w->kslip; r.kinds = w->kinds; r.sine = w->sine; r.speed = w->speed;
#ifdef LATER
    r.wide = w->wide;
#endif
    return r;
}

FN long dkey(double v) { long b = DBITS(v); return b < 0 ? SIGN64 - b : b; }
#define LT(a, b) (dkey(a) < dkey(b))
#define NE(a, b) (dkey(a) != dkey(b))
#define NEG(a) (dkey(a) < 0)
#define POS(a) (DBITS(a) > 0)
#define NONZERO(a) ((DBITS(a) & 0x7fffffffffffffffL) != 0)
#define ABSLT(a, b) ((DBITS(a) & 0x7fffffffffffffffL) < DBITS(b))

FN int low64(double v) {
    long b = DBITS(v);
    int e = (int) (b >> 52) & 0x7ff;
    ulong m = e == 0 ? 0UL : (ulong) ((b & MANT) | IMPL);
    int s = min(1069 - e, 63);
    int q = (int) (m >> s);
    int r = (m << (64 - s)) != 0UL;
    return b < 0 ? -q - r : q;
}

FN int high64(double v) {
    long b = DBITS(v);
    int e = (int) (b >> 52) & 0x7ff;
    ulong m = e == 0 ? 0UL : (ulong) ((b & MANT) | IMPL);
    int s = min(1069 - e, 63);
    int q = (int) (m >> s);
    int r = (m << (64 - s)) != 0UL;
    return b < 0 ? -q : q + r;
}

FN long finer(double v) {
    long b = DBITS(v);
    int e = (int) (b >> 52) & 0x7ff;
    long m = e == 0 ? 0L : (b & MANT) | IMPL;
    m = b < 0 ? -m : m;
    return m >> min(1049 - e, 63);
}
RARE int farEnd(double at, double way) { return high64(at + way); }

#define SIDE 39
#define SIDE_AT 629144u
#ifdef LATER
#define TALL(p) ((p)->low ? 106 : 116)
#define TALL_AT(p) ((p)->low ? 419432u : 838864u)
#define HEIGHT(p) ((p)->low ? (double) 1.65F : (double) 1.8F)
#else
#define TALL(p) 116
#define TALL_AT(p) 838864u
#define HEIGHT(p) ((double) 1.8F)
#endif
FN int otherEnd(long v, int size, uint at, double b, double way) {
    uint f = (uint) v & 0xfffffu;
    int h = (int) (v >> 20) + size + (f > at ? 1 : 0);
    if (f - (at - 3u) <= 6u) h = farEnd(b, way);
    return h;
}

FN int ifloor(double v) { return low64(v) >> 6; }
FN int iceil(double v) { return (high64(v) + 63) >> 6; }

FN double edge(int v) {
    uint a = (uint) (v < 0 ? -v : v);
    int s = (int) clz(a);
    ulong m = ((ulong) (a << s) << 21) & (ulong) MANT;
    ulong b = m | (ulong) (uint) (1048 - s) << 52 | (v < 0 ? 0x8000000000000000UL : 0UL);
    return v == 0 ? 0.0 : as_double(b);
}

FN double halve(double v) { return (DBITS(v) & 0x7fffffffffffffffL) == 0 ? v : as_double(DBITS(v) - IMPL); }

FN double widen(float v) {
    uint b = as_uint(v);
    ulong m = (ulong) (b & 0x7fffffffu) << 29;
    return as_double(((b & 0x7fffffffu) == 0u ? 0UL : m + (896UL << 52)) | (ulong) (b & 0x80000000u) << 32);
}

FN float overDiagonal(float a) {
    float q = a * 0.72153753F;
    return fma(fma(-q, 1.38592935F, a), 0.72153753F, q);
}

#ifdef NATIVE_F32
FN float fdivide(float a, float b) { return a / b; }
FN float froot(float a) { return sqrt(a); }
#else
FN float fdivide(float a, float b) { return (float) ((double) a / (double) b); }
FN float froot(float a) { return (float) sqrt((double) a); }
#endif

FN float over180(float a) {
    float q = a * 0.0055555557F;
    return fma(fma(-q, 180.0F, a), 0.0055555557F, q);
}

FN float sinRad(const World* w, float rad) { return w->sine[(int) (rad * 10430.378F) & 65535]; }
FN float cosRad(const World* w, float rad) { return w->sine[(int) (rad * 10430.378F + 16384.0F) & 65535]; }

FN int cellIndex(int dx, int dy, int dz, int sx, int sy, int sz) {
    if ((uint) dx >= (uint) sx || (uint) dy >= (uint) sy || (uint) dz >= (uint) sz) return -1;
    return (dy * sz + dz) * sx + dx;
}

FN int cellAtR(const WorldR* w, int x, int y, int z) {
    int i = cellIndex(x - w->x0, y - w->y0, z - w->z0, w->sx, w->sy, w->sz);
    return i < 0 ? 0 : w->cells[i];
}

FN int cellAt(const World* w, int x, int y, int z) {
    int i = cellIndex(x - w->x0, y - w->y0, z - w->z0, w->sx, w->sy, w->sz);
    return i < 0 ? 0 : w->cells[i];
}

FN int flagsAt(const World* w, int x, int y, int z) { return w->kflags[cellAt(w, x, y, z)]; }
FN int flagsAtR(const WorldR* w, int x, int y, int z) { return w->kflags[cellAtR(w, x, y, z)]; }

#define real double
#define LE(a, b) (dkey(a) <= dkey(b))
FN double dabs(double v) { return as_double(DBITS(v) & 0x7fffffffffffffffL); }

FN ulong2 nearAt(const World* w, int x, int y, int z) {
    int i = cellIndex(x - w->x0 + 2, y - w->y0 + 4, z - w->z0 + 2, w->sx + 2, w->sy + 5, w->sz + 2);
    return i < 0 ? (ulong2) (0UL, 0UL) : w->near[i];
}

FN uint around(ulong2 n) { return (uint) (n.x >> 32); }

FN uint span(int c0, int c1) { return c1 < c0 ? 0u : ((2u << c1) - (1u << c0)); }
FN uint columns(uint xs, uint zs) { return ((zs & 1u) | (zs & 2u) << 2 | (zs & 4u) << 4) * xs; }
FN ulong stack(uint cols, int l0, int l1) {
    if (l1 < l0) return 0UL;
    ulong all = (ulong) cols * LAYERS54;
    return all & (~0UL << (9 * l0)) & (CELLS54 >> (45 - 9 * l1));
}

FN ulong layers(int l0, int l1) { return (~0UL << (9 * l0)) & (CELLS54 >> (45 - 9 * l1)); }

FN uint flat(ulong m) {
    m |= m >> 27;
    uint a = (uint) m & 0x7ffffffu;
    return (a | a >> 9 | a >> 18) & 511u;
}

typedef struct { int x0, y0, z0, x1, y1, z1; } Box;

FN Box unfold(ulong b, int bx, int by, int bz) {
    Box r;
    uint lo = (uint) b, hi = (uint) (b >> 32);
    r.x0 = bx + (int) (lo & 255u); r.y0 = by + (int) (lo >> 8 & 255u); r.z0 = bz + (int) (lo >> 16 & 255u);
    r.x1 = bx + (int) (lo >> 24); r.y1 = by + (int) (hi & 255u); r.z1 = bz + (int) (hi >> 8 & 255u);
    return r;
}

typedef struct { int x, y, z; } Cell;

#define EACH_BOX(o, c) \
    while (o) { \
        int bit_ = 63 - (int) clz(o & (0UL - o)); \
        o &= o - 1UL; \
        int layer_ = bit_ / 9; \
        int flat_ = bit_ - layer_ * 9; \
        int row_ = (flat_ * 11) >> 5; \
        int X_ = (c).x + flat_ - row_ * 3, Y_ = (c).y + layer_ - 1, Z_ = (c).z + row_; \
        int k_ = w->cells[((Y_ - w->y0) * w->sz + Z_ - w->z0) * w->sx + X_ - w->x0]; \
        ulong b_ = w->kinds[k_]; \
        int more_ = (int) (b_ >> 48) & 15, at_ = (int) (b_ >> 52); \
        for (;;) { \
            Box q = unfold(b_, X_ * 64 - 64, Y_ * 64 - 64, Z_ * 64 - 64);

#define END_BOX \
            if (more_-- == 0) break; \
            b_ = w->kinds[at_++]; \
        } \
    }

#define NONE 0x7fffffff

FN int floorUnder(const World* w, ulong2 n, Cell c, uint cols, int lx, int hx, int lz, int hz, int from, int to) {
    int best = NONE;
    int base = c.y * 64;
    ulong full = n.y & stack(cols, max(((to - base) >> 6) + 1, 1), min((from - base) >> 6, 5));
    if (full) best = base + (63 - (int) clz(full)) / 9 * 64;
    ulong o = (n.x & ~n.y) & stack(cols, max((to - base) >> 6, 0), min(((from - base) >> 6) + 1, 5));
    EACH_BOX(o, c)
        if (q.x0 < hx && lx < q.x1 && q.z0 < hz && lz < q.z1 && q.y1 <= from && q.y1 > to && (best == NONE || q.y1 > best)) best = q.y1;
    END_BOX
    return best;
}

FN int roofOver(const World* w, ulong2 n, Cell c, uint cols, int lx, int hx, int lz, int hz, int from, int to) {
    int best = NONE;
    int base = c.y * 64;
    ulong full = n.y & stack(cols, max(((from - base + 63) >> 6) + 1, 1), min(((to - base - 1) >> 6) + 1, 5));
    if (full) best = base + (63 - (int) clz(full & (0UL - full))) / 9 * 64 - 64;
    ulong o = (n.x & ~n.y) & stack(cols, max(((from - base) >> 6) + 1, 0), min(((to - base - 1) >> 6) + 1, 5));
    EACH_BOX(o, c)
        if (q.x0 < hx && lx < q.x1 && q.z0 < hz && lz < q.z1 && q.y0 >= from && q.y0 < to && q.y0 < best) best = q.y0;
    END_BOX
    return best;
}

FN int wallAhead(const World* w, ulong2 n, Cell c, int alongZ, int up, int bl, int bh, int ly, int hy, int from, int to) {
    int ca = (alongZ ? c.z : c.x) * 64, cb = (alongZ ? c.x : c.z) * 64, cy = c.y * 64;
    uint across = span((bl - cb) >> 6, (bh - cb - 1) >> 6);
    int l0 = ((ly - cy) >> 6) + 1, l1 = ((hy - cy - 1) >> 6) + 1;
    int c0 = up ? (from - ca + 63) >> 6 : (to - ca) >> 6;
    int c1 = up ? (to - ca - 1) >> 6 : ((from - ca) >> 6) - 1;
    uint way = span(max(c0, 0), min(c1, 2));
    int best = NONE;
    if (way) {
        ulong full = n.y & stack(alongZ ? columns(across, way) : columns(way, across), max(l0, 1), l1);
        if (full) {
            ulong f0 = alongZ ? 0x7UL * LAYERS54 : 0x49UL * LAYERS54;
            int s = alongZ ? 3 : 1;
            int first = full & f0 ? 0 : (full & f0 << s ? 1 : 2);
            int last = full & f0 << 2 * s ? 2 : (full & f0 << s ? 1 : 0);
            best = up ? ca + first * 64 : ca + last * 64 + 64;
        }
    }
    uint all = up ? span(max((from - ca) >> 6, 0), min((to - ca - 1) >> 6, 2)) : span(max((to - ca) >> 6, 0), min((from - ca) >> 6, 2));
    ulong o = (n.x & ~n.y) & stack(alongZ ? columns(across, all) : columns(all, across), max(l0 - 1, 0), l1);
    EACH_BOX(o, c)
        int a0 = alongZ ? q.z0 : q.x0, a1 = alongZ ? q.z1 : q.x1, b0 = alongZ ? q.x0 : q.z0, b1 = alongZ ? q.x1 : q.z1;
        if (b0 < bh && bl < b1 && q.y0 < hy && ly < q.y1) {
            if (up) { if (a0 >= from && a0 < to && a0 < best) best = a0; }
            else if (a1 <= from && a1 > to && (best == NONE || a1 > best)) best = a1;
        }
    END_BOX
    return best;
}

FN int sideCube(uint t, int up, int from, int to) {
    int c0 = up ? (from + 63) >> 6 : to >> 6, c1 = up ? (to - 1) >> 6 : (from >> 6) - 1;
    t &= span(c0, min(c1, 2));
    if (t == 0u) return NONE;
    return up ? ((t & 1u) ? 0 : (t & 2u) ? 64 : 128) : ((t & 4u) ? 192 : (t & 2u) ? 128 : 64);
}

FN int anyBox(const World* w, ulong2 n, Cell c, int lx, int ly, int lz, int hx, int hy, int hz) {
    int x = c.x * 64, y = c.y * 64, z = c.z * 64;
    uint cols = columns(span((lx - x) >> 6, (hx - x - 1) >> 6), span((lz - z) >> 6, (hz - z - 1) >> 6));
    int l0 = ((ly - y) >> 6) + 1, l1 = ((hy - y - 1) >> 6) + 1;
    if (n.y & stack(cols, max(l0, 1), l1)) return 1;
    ulong o = (n.x & ~n.y) & stack(cols, max(l0 - 1, 0), l1);
    int hit = 0;
    EACH_BOX(o, c)
        if (q.x0 < hx && lx < q.x1 && q.y0 < hy && ly < q.y1 && q.z0 < hz && lz < q.z1) hit = 1;
    END_BOX
    return hit;
}

FN int decayAt(const WorldR* w, int x, int y, int z, int material) {
    int c = cellAtR(w, x, y, z);
    if (!(w->kflags[c] & material)) return -1;
    return w->kmeta[c] >= 8 ? 0 : w->kmeta[c];
}

FN int sideSolid(const WorldR* w, int x, int y, int z, int material) {
    int f = flagsAtR(w, x, y, z);
    if (f & material) return 0;
#ifdef LATER
    return (f & K_SIDE) != 0;
#else
    if (f & K_ICE) return 0;
    return (f & K_SOLID) != 0;
#endif
}

FN void flowVector(const WorldR* w, int x, int y, int z, int material, double* o) {
    double vx = 0.0, vy = 0.0, vz = 0.0;
    int decay = decayAt(w, x, y, z, material);
    for (int s = 0; s < 4; s++) {
        int hx = s == 1 ? 1 : (s == 3 ? -1 : 0);
        int hz = s == 0 ? -1 : (s == 2 ? 1 : 0);
        int nx = x + hx, nz = z + hz;
        int j = decayAt(w, nx, y, nz, material);
        if (j < 0) {
            if (!(flagsAtR(w, nx, y, nz) & K_BLOCKS)) {
                j = decayAt(w, nx, y - 1, nz, material);
                if (j >= 0) {
                    int m = j - (decay - 8);
                    vx += (double) (hx * m);
                    vz += (double) (hz * m);
                }
            }
        } else {
            int m = j - decay;
            vx += (double) (hx * m);
            vz += (double) (hz * m);
        }
    }
    if (w->kmeta[cellAtR(w, x, y, z)] >= 8) {
        for (int s = 0; s < 4; s++) {
            int hx = s == 1 ? 1 : (s == 3 ? -1 : 0);
            int hz = s == 0 ? -1 : (s == 2 ? 1 : 0);
            int nx = x + hx, nz = z + hz;
            if (sideSolid(w, nx, y, nz, material) || sideSolid(w, nx, y + 1, nz, material)) {
                double n = (double) (float) sqrt(vx * vx + vy * vy + vz * vz);
                if (n < 1.0E-4) { vx = 0.0; vy = 0.0; vz = 0.0; }
                else { vx /= n; vy /= n; vz /= n; }
                vy += -6.0;
                break;
            }
        }
    }
    double n = (double) (float) sqrt(vx * vx + vy * vy + vz * vz);
    if (n < 1.0E-4) { o[0] = 0.0; o[1] = 0.0; o[2] = 0.0; }
    else { o[0] = vx / n; o[1] = vy / n; o[2] = vz / n; }
}

typedef struct { double x, y, z; int found; } Push;

RARE Push waterPush(WorldR world, double pax, double pay, double paz, double pbx, double pby, double pbz) {
    const WorldR* w = &world;
    double ax = pax + 0.001, ay = pay + 0.4000000059604645 + 0.001, az = paz + 0.001;
    double bx = pbx - 0.001, by = pby + -0.4000000059604645 - 0.001, bz = pbz - 0.001;
    int i = ifloor(ax), j = FLUID_END(bx), k = ifloor(ay), l = FLUID_END(by), i1 = ifloor(az), j1 = FLUID_END(bz);
    Push p;
    p.found = 0;
    double vx = 0.0, vy = 0.0, vz = 0.0;
    for (int x = i; x < j; x++) {
        for (int y = k; y < l; y++) {
            for (int z = i1; z < j1; z++) {
                int c = cellAtR(w, x, y, z);
                if (!(w->kflags[c] & K_WATER)) continue;
                int meta = w->kmeta[c];
                if (meta >= 8) meta = 0;
                double d0 = (double) ((float) (y + 1) - (float) ((double) (float) (meta + 1) / 9.0));
                if ((double) l >= d0) {
                    double f[3];
                    p.found |= 1;
                    flowVector(w, x, y, z, K_WATER, f);
                    vx += f[0]; vy += f[1]; vz += f[2];
                }
            }
        }
    }
    double n = (double) (float) sqrt(vx * vx + vy * vy + vz * vz);
    p.x = 0.0; p.y = 0.0; p.z = 0.0;
    if (n >= 1.0E-4) {
        p.x = vx / n * 0.014;
        p.y = vy / n * 0.014;
        p.z = vz / n * 0.014;
        p.found |= 2;
    }
    return p;
}

FN void waterMove(const World* w, P* p) {
    Push u = waterPush(rareWorld(w), p->ax, p->ay, p->az, p->bx, p->by, p->bz);
    if (u.found & 2) { p->mx += u.x; p->my += u.y; p->mz += u.z; }
    p->water = u.found & 1;
}

RARE int inLava(WorldR world, double ax, double ay, double az, double bx, double by, double bz) {
    const WorldR* w = &world;
    int i = ifloor(ax - -0.10000000149011612), j = FLUID_END(bx + -0.10000000149011612);
    int k = ifloor(ay - -0.4000000059604645), l = FLUID_END(by + -0.4000000059604645);
    int i1 = ifloor(az - -0.10000000149011612), j1 = FLUID_END(bz + -0.10000000149011612);
    for (int x = i; x < j; x++)
        for (int y = k; y < l; y++)
            for (int z = i1; z < j1; z++)
                if (flagsAtR(w, x, y, z) & K_LAVA) return 1;
    return 0;
}

#ifdef LATER
#define CELL_ENDS(w, bx, by, bz, X0, Z0, X1, Y1, Z1) if ((w)->wide) { X0--; Z0--; X1 = iceil(bx) + 1; Y1 = iceil(by) + 1; Z1 = iceil(bz) + 1; }
#define CELL_TOP(w, X, Z, X0, Z0, X1, Y1, Z1) int top_ = Y1; \
    if ((w)->wide) { int onX = X == X0 || X == X1 - 1, onZ = Z == Z0 || Z == Z1 - 1; if (onX && onZ) continue; if (onX || onZ) top_--; }
#else
#define CELL_ENDS(w, bx, by, bz, X0, Z0, X1, Y1, Z1)
#define CELL_TOP(w, X, Z, X0, Z0, X1, Y1, Z1) int top_ = Y1;
#endif

FN int cellHit(const World* w, int X, int Y, int Z, int lx, int ly, int lz, int hx, int hy, int hz) {
    ulong b = w->kinds[cellAt(w, X, Y, Z)];
    if (b == 0UL) return 0;
    int more = (int) (b >> 48) & 15, at = (int) (b >> 52);
    for (;;) {
        Box q = unfold(b, X * 64 - 64, Y * 64 - 64, Z * 64 - 64);
        if (q.x0 < hx && lx < q.x1 && q.y0 < hy && ly < q.y1 && q.z0 < hz && lz < q.z1) return 1;
        if (more-- == 0) return 0;
        b = w->kinds[at++];
    }
}

RARE int boxed(World world, double ax, double ay, double az, double bx, double by, double bz) {
    const World* w = &world;
    int lx = low64(ax), ly = low64(ay), lz = low64(az), hx = high64(bx), hy = high64(by), hz = high64(bz);
    int i = lx >> 6, i1 = lz >> 6, j = ifloor(bx + 1.0), l = ifloor(by + 1.0), j1 = ifloor(bz + 1.0);
    CELL_ENDS(w, bx, by, bz, i, i1, j, l, j1)
    for (int X = i; X < j; X++)
        for (int Z = i1; Z < j1; Z++) {
            CELL_TOP(w, X, Z, i, i1, j, l, j1)
            for (int Y = (ly >> 6) - 1; Y < top_; Y++)
                if (cellHit(w, X, Y, Z, lx, ly, lz, hx, hy, hz)) return 1;
        }
    return 0;
}

RARE int offsetFree(World world, double ax, double ay, double az, double bx, double by, double bz) {
    const World* w = &world;
    if (boxed(world, ax, ay, az, bx, by, bz)) return 0;
    int j = LAST_CELL(bx), l = LAST_CELL(by), j1 = LAST_CELL(bz);
    for (int X = ifloor(ax); X <= j; X++)
        for (int Y = ifloor(ay); Y <= l; Y++)
            for (int Z = ifloor(az); Z <= j1; Z++)
                if (flagsAt(w, X, Y, Z) & (K_WATER | K_LAVA)) return 0;
    return 1;
}

FN double sneakStep(double v) {
    if (v < 0.05 && v >= -0.05) return 0.0;
    return v > 0.0 ? v - 0.05 : v + 0.05;
}

RARE double2 stayOn(World world, double x, double z, double ax, double ay, double az, double bx, double by, double bz) {
    const World* w = &world;
    double ay1 = ay - SNEAK_PROBE, by1 = by - SNEAK_PROBE;
    int ly = low64(ay1), hy = high64(by1);
    int lx = low64(ax), lz = low64(az), hx = high64(bx), hz = high64(bz);
    Cell c;
    c.x = min(lx, low64(ax + x)) >> 6;
    c.y = ly >> 6;
    c.z = min(lz, low64(az + z)) >> 6;
    ulong2 n = nearAt(w, c.x, c.y, c.z);
    int scan = OUT_OF_CELL(w, n) || (max(hx, high64(bx + x)) >> 6) - c.x > 2 || (max(hz, high64(bz + z)) >> 6) - c.z > 2;
    for (int turn = 0; turn < 3; ) {
        double dx = turn == 1 ? 0.0 : x, dz = turn == 0 ? 0.0 : z;
        int go = turn == 0 ? NONZERO(x) : turn == 1 ? NONZERO(z) : NONZERO(x) && NONZERO(z);
        if (go) {
            double ax1 = ax + dx, bx1 = bx + dx, az1 = az + dz, bz1 = bz + dz;
            go = scan ? !boxed(world, ax1, ay1, az1, bx1, by1, bz1) : !anyBox(w, n, c, low64(ax1), ly, low64(az1), high64(bx1), hy, high64(bz1));
        }
        if (!go) { turn++; continue; }
        if (turn != 1) x = sneakStep(x);
        if (turn != 0) z = sneakStep(z);
    }
    return (double2) (x, z);
}

typedef struct { double ax, ay, az, bx, by, bz; int lx, ly, lz, hx, hy, hz, stop; } Moved;

#define STOP_X 1
#define STOP_Y 2
#define STOP_Z 4

FN uint footprint(Cell c, int lx, int hx, int lz, int hz) {
    return columns(span((lx >> 6) - c.x, ((hx - 1) >> 6) - c.x), span((lz >> 6) - c.z, ((hz - 1) >> 6) - c.z));
}

typedef struct { int lx, ly, lz, hx, hy, hz, x0, z0, ex, ey, ez; } Reach;

FN double pushOut(const World* w, Reach g, int axis, double lead, int lx, int ly, int lz, int hx, int hy, int hz, double d) {
    if (!NONZERO(d)) return d;
    int up = POS(d), from = up ? high64(lead) : low64(lead), best = NONE;
    for (int X = g.x0; X < g.ex; X++)
        for (int Z = g.z0; Z < g.ez; Z++) {
            CELL_TOP(w, X, Z, g.x0, g.z0, g.ex, g.ey, g.ez)
            for (int Y = (g.ly >> 6) - 1; Y < top_; Y++) {
                ulong b = w->kinds[cellAt(w, X, Y, Z)];
                if (b == 0UL) continue;
                int more = (int) (b >> 48) & 15, at = (int) (b >> 52);
                for (;;) {
                    Box q = unfold(b, X * 64 - 64, Y * 64 - 64, Z * 64 - 64);
                    if (q.x0 < g.hx && g.lx < q.x1 && q.y0 < g.hy && g.ly < q.y1 && q.z0 < g.hz && g.lz < q.z1
                            && (axis == 0 || (q.x0 < hx && lx < q.x1)) && (axis == 1 || (q.y0 < hy && ly < q.y1)) && (axis == 2 || (q.z0 < hz && lz < q.z1))) {
                        int f = up ? (axis == 0 ? q.x0 : axis == 1 ? q.y0 : q.z0) : (axis == 0 ? q.x1 : axis == 1 ? q.y1 : q.z1);
                        if (up ? f >= from && f < best : f <= from && (best == NONE || f > best)) best = f;
                    }
                    if (more-- == 0) break;
                    b = w->kinds[at++];
                }
            }
        }
    if (best == NONE) return d;
    double e = edge(best) - lead;
    return (up ? LT(e, d) : LT(d, e)) ? e : d;
}

RARE Moved moveWide(World world, int ground, double ax, double ay, double az, double bx, double by, double bz, double x, double y, double z) {
    const World* w = &world;
    int lx = low64(ax), ly = low64(ay), lz = low64(az), hx = high64(bx), hy = high64(by), hz = high64(bz);
    Reach g;
    g.lx = NEG(x) ? low64(ax + x) : lx; g.hx = POS(x) ? high64(bx + x) : hx;
    g.ly = NEG(y) ? low64(ay + y) : ly; g.hy = POS(y) ? high64(by + y) : hy;
    g.lz = NEG(z) ? low64(az + z) : lz; g.hz = POS(z) ? high64(bz + z) : hz;
    double tx = POS(x) ? bx + x : bx, ty = POS(y) ? by + y : by, tz = POS(z) ? bz + z : bz;
    g.x0 = g.lx >> 6; g.z0 = g.lz >> 6; g.ex = ifloor(tx + 1.0); g.ey = ifloor(ty + 1.0); g.ez = ifloor(tz + 1.0);
    CELL_ENDS(w, tx, ty, tz, g.x0, g.z0, g.ex, g.ey, g.ez)
    double wy = pushOut(w, g, 1, POS(y) ? by : ay, lx, ly, lz, hx, hy, hz, y);
    int l = low64(ay + wy), h = high64(by + wy);
    double wx = pushOut(w, g, 0, POS(x) ? bx : ax, lx, l, lz, hx, h, hz, x);
    double wz = pushOut(w, g, 2, POS(z) ? bz : az, low64(ax + wx), l, lz, high64(bx + wx), h, hz, z);
    double lift = 0.0;
    if ((ground || (NE(wy, y) && NEG(y))) && (NE(wx, x) || NE(wz, z))) {
        const double step = (double) 0.6F;
        g.ly = ly; g.hy = high64(by + step); g.ey = ifloor(by + step + 1.0);
#ifdef LATER
        if (w->wide) g.ey = iceil(by + step) + 1;
#endif
        double up[2], gx[2], gz[2];
        for (int i = 0; i < 2; i++) {
            up[i] = i == 0 ? pushOut(w, g, 1, by, g.lx, ly, g.lz, g.hx, hy, g.hz, step) : pushOut(w, g, 1, by, lx, ly, lz, hx, hy, hz, step);
            int l2 = low64(ay + up[i]), h2 = high64(by + up[i]);
            gx[i] = pushOut(w, g, 0, POS(x) ? bx : ax, lx, l2, lz, hx, h2, hz, x);
            gz[i] = pushOut(w, g, 2, POS(z) ? bz : az, low64(ax + gx[i]), l2, lz, high64(bx + gx[i]), h2, hz, z);
        }
        int k = gx[0] * gx[0] + gz[0] * gz[0] > gx[1] * gx[1] + gz[1] * gz[1] ? 0 : 1;
        if (!(wx * wx + wz * wz >= gx[k] * gx[k] + gz[k] * gz[k])) {
            wx = gx[k]; wz = gz[k]; lift = up[k];
            wy = pushOut(w, g, 1, ay + lift, low64(ax + wx), 0, low64(az + wz), high64(bx + wx), 0, high64(bz + wz), -lift);
        }
    }
    Moved r;
    r.ax = ax + wx; r.ay = ay + lift + wy; r.az = az + wz;
    r.bx = bx + wx; r.by = by + lift + wy; r.bz = bz + wz;
    r.lx = low64(r.ax); r.ly = low64(r.ay); r.lz = low64(r.az); r.hx = high64(r.bx); r.hy = high64(r.by); r.hz = high64(r.bz);
    r.stop = (NE(x, wx) ? STOP_X : 0) | (NE(y, wy) ? STOP_Y : 0) | (NE(z, wz) ? STOP_Z : 0);
    return r;
}

RARE int cornerWall(World world, ulong2 n, Cell c, int up, int bl, int bh, int ly, int hy, int from, int to) {
    return wallAhead(&world, n, c, 1, up, bl, bh, ly, hy, from, to);
}

FN int halt(int f, int up, double lead, double* d, int size, int* l, int* h) {
    double g = edge(f), e = g - lead;
    if (!(up ? LT(e, *d) : LT(*d, e))) return 0;
    double at = lead + e;
    int past = NE(at, g) && LT(at, g) != up ? 1 : 0;
    *d = e;
    *l = up ? f - size : f - past;
    *h = up ? f + past : f + size;
    return 1;
}

typedef struct {
    ulong2 n;
    Cell c;
    uint all;
    int upX, upZ, tall, lx, hx, lz, hz, nlx, nhx, nlz, nhz;
    double x, z, ax, az, bx, bz;
} Way;

typedef struct { double x, z; int lx, hx, lz, hz, stop, held; } Walls;

FN int levelAhead(const World* w, const Way* way, uint foot, int lx, int hx, int lz, int hz, int down, int from, int to) {
    ulong2 n = way->n;
    Cell c = way->c;
    ulong part = n.x & ~n.y & CELLS54;
    int low = way->tall;
    int base = c.y * 64, a = from - base, b = to - base;
    ulong cols = (ulong) foot * LAYERS54;
    int l0 = down ? (b >> 6) + 1 : ((a + 63) >> 6) + 1, l1 = down ? a >> 6 : ((b - 1) >> 6) + 1;
    int best = NONE;
    if (l0 <= l1) {
        ulong m = n.y & cols & layers(l0, l1);
        if (m) best = base + (63 - (int) clz(down ? m : m & (0UL - m))) / 9 * 64 - (down ? 0 : 64);
    }
    ulong o = part & cols & layers(down ? (b >> 6) + 1 - low : (a >> 6) + 1, down ? (a >> 6) + 1 : ((b - 1) >> 6) + 1);
    EACH_BOX(o, c)
        if (q.x0 < hx && lx < q.x1 && q.z0 < hz && lz < q.z1) {
            int f = down ? q.y1 : q.y0;
            if (down ? f <= from && f > to && (best == NONE || f > best) : f >= from && f < to && f < best) best = f;
            if (f == from) { o = 0UL; more_ = 0; }
        }
    END_BOX
    return best;
}

FN uint rowsOf(uint cols) { return ((cols & 7u) ? 1u : 0u) | ((cols & 56u) ? 2u : 0u) | ((cols & 448u) ? 4u : 0u); }

FN Walls walls(const World* w, const Way* q0, int ly, int hy, int midL, int midH) {
    Way m = *q0;
    Cell c = m.c;
    int cx = c.x * 64, cz = c.z * 64, base = c.y * 64;
    int wlx = min(m.lx, m.nlx), whx = max(m.hx, m.nhx), f = NONE, g = NONE, fm = NONE, gm = NONE, corner = 0;
    int l0 = ((ly - base) >> 6) + 1, l1 = ((hy - base - 1) >> 6) + 1;
    uint cube = flat(m.n.y & layers(l0, l1)) & m.all;
    ulong o = m.n.x & ~m.n.y & layers(l0 - m.tall, l1) & ((ulong) m.all * LAYERS54);
    EACH_BOX(o, c)
        int core = q.y0 < midH && q.y1 > midL;
        if (q.y0 < hy && ly < q.y1) {
            if (q.z0 < m.hz && m.lz < q.z1) {
                int a = m.upX ? q.x0 : q.x1;
                if (m.upX ? a >= m.hx && a < m.nhx : a <= m.lx && a > m.nlx) {
                    if (f == NONE || (m.upX ? a < f : a > f)) f = a;
                    if (core && (fm == NONE || (m.upX ? a < fm : a > fm))) fm = a;
                }
            }
            if (q.x0 < whx && wlx < q.x1) {
                int a = m.upZ ? q.z0 : q.z1;
                if (m.upZ ? a >= m.hz && a < m.nhz : a <= m.lz && a > m.nlz) {
                    corner = 1;
                    if (q.x0 < m.nhx && m.nlx < q.x1 && (g == NONE || (m.upZ ? a < g : a > g))) g = a;
                    if (core && q.x0 < min(m.nhx, m.hx) && max(m.nlx, m.lx) < q.x1 && (gm == NONE || (m.upZ ? a < gm : a > gm))) gm = a;
                }
            }
        }
    END_BOX
    Walls r;
    r.x = m.x; r.z = m.z; r.lx = m.nlx; r.hx = m.nhx; r.lz = m.nlz; r.hz = m.nhz; r.stop = 0; r.held = 0;
    uint rows = columns(7u, span((m.lz >> 6) - c.z, ((m.hz - 1) >> 6) - c.z));
    int fromX = (m.upX ? m.hx : m.lx) - cx, toX = (m.upX ? m.nhx : m.nlx) - cx, fromZ = (m.upZ ? m.hz : m.lz) - cz, toZ = (m.upZ ? m.nhz : m.nlz) - cz;
    if (cube) {
        uint t = cube & rows;
        int k = sideCube((t | t >> 3 | t >> 6) & 7u, m.upX, fromX, toX);
        if (k != NONE) { k += cx; f = f == NONE ? k : m.upX ? min(f, k) : max(f, k); }
    }
    if (f != NONE && halt(f, m.upX, m.upX ? m.bx : m.ax, &r.x, SIDE, &r.lx, &r.hx)) {
        r.stop = STOP_X;
        if (corner) g = cornerWall(wholeWorld(w), m.n, c, m.upZ, r.lx, r.hx, ly, hy, m.upZ ? m.hz : m.lz, m.upZ ? m.nhz : m.nlz);
    }
    if (cube) {
        int k = sideCube(rowsOf(cube & (span((r.lx >> 6) - c.x, ((r.hx - 1) >> 6) - c.x) * 73u)), m.upZ, fromZ, toZ);
        if (k != NONE) { k += cz; g = g == NONE ? k : m.upZ ? min(g, k) : max(g, k); }
    }
    if (g != NONE && halt(g, m.upZ, m.upZ ? m.bz : m.az, &r.z, SIDE, &r.lz, &r.hz)) r.stop |= STOP_Z;
    if (r.stop && midL < midH) {
        uint mid = flat(m.n.y & layers(((midL - base) >> 6) + 1, ((midH - 1 - base) >> 6) + 1)) & m.all;
        if (mid) {
            uint t = mid & rows;
            int k = sideCube((t | t >> 3 | t >> 6) & 7u, m.upX, fromX, toX);
            if (k != NONE && k + cx == f) fm = f;
            k = sideCube(rowsOf(mid & (span((max(m.nlx, m.lx) >> 6) - c.x, ((min(m.nhx, m.hx) - 1) >> 6) - c.x) * 73u)), m.upZ, fromZ, toZ);
            if (k != NONE && k + cz == g) gm = g;
        }
        r.held = (fm == f ? STOP_X : 0) | (gm == g ? STOP_Z : 0);
    }
    return r;
}

typedef struct {
    World world;
    Way way;
    double ay, by, x, y, z, lift;
    int tall, lx, hx, ly, hy, lz, hz, stop;
    uint tallAt;
} Step;

RARE int stepUp(Step* d) {
    const World* w = &d->world;
    const Way* m = &d->way;
    const double step = (double) 0.6F;
    if (((d->hy + 39) >> 6) - m->c.y > 4) return -1;
    long v = finer(d->ay + step);
    int ly = (int) (v >> 20), hy = otherEnd(v, d->tall, d->tallAt, d->by, step), fa = NONE, fb = NONE;
    if (d->hy != hy) {
        fa = levelAhead(w, m, m->all, min(m->lx, m->nlx), max(m->hx, m->nhx), min(m->lz, m->nlz), max(m->hz, m->nhz), 0, d->hy, hy);
        if (fa != NONE) fb = levelAhead(w, m, footprint(m->c, m->lx, m->hx, m->lz, m->hz), m->lx, m->hx, m->lz, m->hz, 0, d->hy, hy);
    }
    double lift = step, best = 0.0;
    Walls r;
    int bl = ly;
    for (int turn = fa == fb ? 1 : 0; turn < 2; turn++) {
        int f = turn ? fb : fa, l = ly, h = hy;
        double up = step;
        if (f != NONE) halt(f, 1, d->by, &up, d->tall, &l, &h);
        Walls t = walls(w, m, l, h, 0, 0);
        double far = t.x * t.x + t.z * t.z;
        if (turn == 0 || fa == fb || !(best > far)) { r = t; best = far; lift = up; bl = l; }
    }
    if (d->x * d->x + d->z * d->z >= best) return 0;
    double ey = -lift;
    v = finer(d->ay + lift - lift);
    int l = (int) (v >> 20), h = otherEnd(v, d->tall, d->tallAt, d->by + lift, -lift);
    if (bl != l) {
        int f = levelAhead(w, m, footprint(m->c, r.lx, r.hx, r.lz, r.hz), r.lx, r.hx, r.lz, r.hz, 1, bl, l);
        if (f != NONE) halt(f, 0, d->ay + lift, &ey, d->tall, &l, &h);
    }
    d->stop = r.stop | (NE(d->y, ey) ? STOP_Y : 0);
    d->x = r.x; d->z = r.z; d->y = ey; d->lift = lift;
    d->lx = r.lx; d->hx = r.hx; d->lz = r.lz; d->hz = r.hz; d->ly = l; d->hy = h;
    return 1;
}

FN int firm(const P* p, double x, double z) {
    if (!ABSLT(x, 0.12) || !ABSLT(z, 0.12)) return 0;
    int cx = p->lx >> 6, cz = p->lz >> 6;
    if ((NEG(x) && (p->lx & 63) < 8) || (NEG(z) && (p->lz & 63) < 8)) return 0;
    uint cols = columns(span(0, ((p->hx + (POS(x) ? 7 : -1)) >> 6) - cx), span(0, ((p->hz + (POS(z) ? 7 : -1)) >> 6) - cz));
    return ((uint) (p->near.y >> ((p->ly & 63) ? 9 : 0)) & cols) == cols;
}

RARE int touched(World world, double ax, double ay, double az, double bx, double by, double bz) {
    const World* w = &world;
    int X1 = ifloor(bx - 0.001), Y1 = ifloor(by - 0.001), Z1 = ifloor(bz - 0.001), found = 0;
    for (int X = ifloor(ax + 0.001); X <= X1; X++)
        for (int Y = ifloor(ay + 0.001); Y <= Y1; Y++)
            for (int Z = ifloor(az + 0.001); Z <= Z1; Z++) {
                int f = flagsAt(w, X, Y, Z);
                if (f & K_WEB) found |= 1;
                else if (f & K_SOUL) found += 2;
            }
    return found;
}

FN int middle(int l, int h, double x) {
    int s = l + h;
    int a = (s - 1) >> 7, b = (s + 1) >> 7;
    return a == b ? a : ifloor(x);
}

FN int onLadder(const World* w, const P* p) {
    int X = middle(p->lx, p->hx, p->x), Y = p->ly >> 6, Z = middle(p->lz, p->hz, p->z);
#ifdef LATER
    int c = cellAt(w, X, Y, Z), f = w->kflags[c];
    if (f & K_LADDER) return 1;
    if (!(f & K_HATCH)) return 0;
    int under = cellAt(w, X, Y - 1, Z);
    return (w->kflags[under] & K_RUNGS) && w->kmeta[under] == (w->kmeta[c] & 3) + 2;
#else
    return (flagsAt(w, X, Y, Z) & K_LADDER) != 0;
#endif
}

FN void place(P* p) {
    p->x = halve(p->ax + p->bx);
    p->z = halve(p->az + p->bz);
}

#ifdef CROUCH
#define SOFT_COS 0.9902680688920994
#ifdef V263
__constant float INPUT_[36] = {-0x1.6a09e4p-1F, -0x1.6a09e4p-1F, 0x0.0p0F, -0x1.f5c29p-1F, 0x1.6a09e4p-1F, -0x1.6a09e4p-1F, -0x1.f5c29p-1F, 0x0.0p0F, 0x0.0p0F, 0x0.0p0F, 0x1.f5c29p-1F, 0x0.0p0F, -0x1.6a09e4p-1F, 0x1.6a09e4p-1F, 0x0.0p0F, 0x1.f5c29p-1F, 0x1.6a09e4p-1F, 0x1.6a09e4p-1F, -0x1.2d0e58p-2F, -0x1.2d0e58p-2F, 0x0.0p0F, -0x1.2d0e58p-2F, 0x1.2d0e58p-2F, -0x1.2d0e58p-2F, -0x1.2d0e58p-2F, 0x0.0p0F, 0x0.0p0F, 0x0.0p0F, 0x1.2d0e58p-2F, 0x0.0p0F, -0x1.2d0e58p-2F, 0x1.2d0e58p-2F, 0x0.0p0F, 0x1.2d0e58p-2F, 0x1.2d0e58p-2F, 0x1.2d0e58p-2F, };
#else
__constant float INPUT_[36] = {-0x1.f5c29p-1F, -0x1.f5c29p-1F, 0x0.0p0F, -0x1.f5c29p-1F, 0x1.f5c29p-1F, -0x1.f5c29p-1F, -0x1.f5c29p-1F, 0x0.0p0F, 0x0.0p0F, 0x0.0p0F, 0x1.f5c29p-1F, 0x0.0p0F, -0x1.f5c29p-1F, 0x1.f5c29p-1F, 0x0.0p0F, 0x1.f5c29p-1F, 0x1.f5c29p-1F, 0x1.f5c29p-1F, -0x1.2d0e58p-2F, -0x1.2d0e58p-2F, 0x0.0p0F, -0x1.2d0e58p-2F, 0x1.2d0e58p-2F, -0x1.2d0e58p-2F, -0x1.2d0e58p-2F, 0x0.0p0F, 0x0.0p0F, 0x0.0p0F, 0x1.2d0e58p-2F, 0x0.0p0F, -0x1.2d0e58p-2F, 0x1.2d0e58p-2F, 0x0.0p0F, 0x1.2d0e58p-2F, 0x1.2d0e58p-2F, 0x1.2d0e58p-2F, };
#endif

#define K_OTHER (1 << 14)
#define K_PLAINWATER (1 << 15)
#define K_STURDY_N (1 << 16)
#define K_HONEY (1 << 20)
#define SH_GRAIN 21
#define K_CUBE (1 << 26)

#define M_WEB 1
#define M_WATER 2
#define M_LADDER 8
#define M_SOUL 16
#define M_SOFT (1 << 8)
#define M_REFUSED (1 << 9)

#define REFUSE(p) (p)->medium |= M_REFUSED, (p)->over = 1
#define M_LEFT (1 << 10)
#define SH_LX 11
#define SH_LZ 14
#define SH_LY 17
#define M_EYES (1 << 20)
#define M_STAND (1 << 21)
#define M_STANDS (1 << 22)

#define EPS7 1.0E-7
#define SAME5 ((real) 1.0E-5F)
#define STEPF 0.6F
#define DEG 0.017453292F
#define HALFW ((real) 0.3F)
#define LADDERV ((real) 0.15F)
#define GRAV 0.08
#define DRAGF ((real) 0.98F)
#define BELOW_PUSH ((real) 0.500001F)
#define BELOW_LEGACY ((real) 0.2F)

#define GT(a, b) LT(b, a)
#define GE(a, b) LE(b, a)
#define AGE(a, b) (!ABSLT(a, b))
FN real rmin(real a, real b) { return LT(b, a) ? b : a; }
FN real rmax(real a, real b) { return LT(a, b) ? b : a; }

#ifdef V263
FN float sinC(const World* w, float rad) { return w->sine[(int) ((long) ((double) rad * 10430.378350470453) & 65535L)]; }
FN float cosC(const World* w, float rad) { return w->sine[(int) ((long) ((double) rad * 10430.378350470453 + 16384.0) & 65535L)]; }
#else
#define sinC sinRad
#define cosC cosRad
#endif

FN int marksOf(ulong2 n);
#define N_ALL -1
FN int nearBox(const World* w, int x0, int y0, int z0, int x1, int y1, int z1) {
    if (x1 - x0 > 2 || z1 - z0 > 2 || y1 - y0 > 4) return N_ALL;
    return marksOf(nearAt(w, x0, y0, z0));
}
FN int nearPlayer(const World* w, const P* p) { return nearBox(w, ifloor(p->ax), ifloor(p->ay) - 1, ifloor(p->az), ifloor(p->bx), ifloor(p->by), ifloor(p->bz)); }

FN void placeC(P* p, real x, real y, real z) {
    p->x = x; p->z = z;
    p->ax = x - HALFW; p->ay = y; p->az = z - HALFW;
    p->bx = x + HALFW; p->by = y + (real) (p->low ? 1.5F : 1.8F); p->bz = z + HALFW;
}

#define N_BOXED 2048
#define N_HATCH 8
#define LO7(v) low64((v) + EPS7)
#define HI7(v) (low64((v) - EPS7) + 1)
#define UP7(v) high64((v) - EPS7)

FN int marksOf(ulong2 n) {
    uint u = around(n);
    return (int) ((u >> 22 & 7u) | (u >> 21 & 48u) | (u >> 27 & 8u)) | ((n.x & CELLS54) ? N_BOXED : 0);
}
FN Box boxOf(ulong b, int x, int y, int z) { return unfold(b, x * 64 - 64, y * 64 - 64, z * 64 - 64); }

typedef struct { int x0, y0, z0, x1, y1, z1, lx, ly, lz, hx, hy, hz; } Grid;
FN Grid gridOf(real ax, real ay, real az, real bx, real by, real bz) {
    Grid g;
    g.x0 = low64(ax); g.y0 = low64(ay); g.z0 = low64(az); g.x1 = high64(bx); g.y1 = high64(by); g.z1 = high64(bz);
    g.lx = LO7(ax); g.ly = LO7(ay); g.lz = LO7(az); g.hx = UP7(bx); g.hy = UP7(by); g.hz = UP7(bz);
    return g;
}

FN int touchesC(const World* w, const Grid* g, int c, int x, int y, int z) {
    ulong b = w->kinds[c];
    if (b == 0UL) return 0;
    if (w->kflags[c] & K_CUBE)
        return x * 64 < g->x1 && g->x0 < x * 64 + 64 && y * 64 < g->y1 && g->y0 < y * 64 + 64 && z * 64 < g->z1 && g->z0 < z * 64 + 64;
    int more = (int) (b >> 48) & 15, at = (int) (b >> 52);
    for (;;) {
        Box q = boxOf(b, x, y, z);
        if (q.x0 < g->hx && g->lx < q.x1 && q.y0 < g->hy && g->ly < q.y1 && q.z0 < g->hz && g->lz < q.z1) return 1;
        if (more-- == 0) return 0;
        b = w->kinds[at++];
    }
}

#define MAXB 40
typedef struct { int n, near; Box b[MAXB]; char g[MAXB]; } List;

FN int gatherC(const World* w, P* p, List* o, real ax, real ay, real az, real bx, real by, real bz, int onlyAny) {
    int x0 = ifloor(ax), y0 = ifloor(ay), z0 = ifloor(az), x1 = ifloor(bx), y1 = ifloor(by), z1 = ifloor(bz);
    int near = nearBox(w, x0, y0, z0, x1, y1, z1);
    if (!onlyAny) { o->n = 0; o->near = near; }
    if ((near & N_BOXED) == 0) return 0;
    Grid g = gridOf(ax, ay, az, bx, by, bz);
    for (int z = z0; z <= z1; z++)
        for (int x = x0; x <= x1; x++)
            for (int y = y0 - 1; y <= y1; y++) {
                int c = cellAt(w, x, y, z);
                if (!touchesC(w, &g, c, x, y, z)) continue;
                if (onlyAny) return 1;
                ulong b = w->kinds[c];
                int more = (int) (b >> 48) & 15, at = (int) (b >> 52);
                for (int q = 0; ; q++) {
                    if (o->n < MAXB) {
                        o->b[o->n] = boxOf(b, x, y, z);
                        o->g[o->n] = q > 0 ? -1 : (char) (w->kflags[c] >> SH_GRAIN & 15);
                        o->n++;
                    } else p->over = 1;
                    if (q == more) break;
                    b = w->kinds[at++];
                }
            }
    return onlyAny ? 0 : o->n > 0;
}

FN int clearC(const World* w, P* p, real ax, real ay, real az, real bx, real by, real bz) {
    Grid g = gridOf(ax, ay, az, bx, by, bz);
    Cell c;
    c.x = g.x0 >> 6; c.y = g.y0 >> 6; c.z = g.z0 >> 6;
    ulong2 n = nearAt(w, c.x, c.y, c.z);
    if ((around(n) & NOVER) || ((g.x1 - 1) >> 6) - c.x > 2 || ((g.z1 - 1) >> 6) - c.z > 2 || ((g.y1 - 1) >> 6) - c.y > 4) return !gatherC(w, p, 0, ax, ay, az, bx, by, bz, 1);
    if ((n.x & CELLS54) == 0UL) return 1;
    uint cols = columns(span(0, ((g.x1 - 1) >> 6) - c.x), span(0, ((g.z1 - 1) >> 6) - c.z));
    ulong all = stack(cols, 0, ((g.y1 - 1) >> 6) - c.y + 1);
    if (n.y & all & ~511UL) return 0;
    ulong o = n.x & all;
    int hit = 0;
    EACH_BOX(o, c)
        if (q.x0 < g.hx && g.lx < q.x1 && q.y0 < g.hy && g.ly < q.y1 && q.z0 < g.hz && g.lz < q.z1) hit = 1;
    END_BOX
    return !hit;
}

#define OFFSET(name, LO, HI, ALO, AHI, BLO, BHI) \
FN real name(const World* w, const List* o, real lo, real hi, real alo, real ahi, real blo, real bhi, real d) { \
    int al = LO7(alo), ah = HI7(ahi), bl = LO7(blo), bh = HI7(bhi), from = HI7(hi), to = LO7(lo); \
    for (int i = 0; i < o->n; i++) { \
        if (ABSLT(d, EPS7) && o->g[i] >= 0) return 0.0; \
        Box q = o->b[i]; \
        if (!(al < q.AHI && q.ALO < ah && bl < q.BHI && q.BLO < bh)) continue; \
        if (POS(d)) { if (q.LO >= from) d = rmin(d, edge(q.LO) - hi); } \
        else if (q.HI <= to) d = rmax(d, edge(q.HI) - lo); \
    } \
    return d; \
}
OFFSET(offY, y0, y1, x0, x1, z0, z1)
OFFSET(offZ, z0, z1, x0, x1, y0, y1)
OFFSET(offX, x0, x1, y0, y1, z0, z1)

FN void slideC(const World* w, const List* o, real ax, real ay, real az, real bx, real by, real bz, real x, real y, real z, real* r) {
    r[0] = x; r[1] = y; r[2] = z;
    if (o->n == 0) return;
    if (NONZERO(y)) { r[1] = offY(w, o, ay, by, ax, bx, az, bz, y); ay += r[1]; by += r[1]; }
    if (LT(dabs(x), dabs(z))) {
        r[2] = offZ(w, o, az, bz, ax, bx, ay, by, z);
        if (NONZERO(x)) r[0] = offX(w, o, ax, bx, ay, by, az + r[2], bz + r[2], x);
    } else if (NONZERO(x)) {
        r[0] = offX(w, o, ax, bx, ay, by, az, bz, x);
        if (NONZERO(z)) r[2] = offZ(w, o, az, bz, ax + r[0], bx + r[0], ay, by, z);
    }
}

FN real stopC(int f, real lead, real d, int* odd) {
    if (f == NONE) return d;
    real e = edge(f) - lead;
    if (POS(d) ? !LT(e, d) : !LT(d, e)) return d;
    if ((NONZERO(e) && ABSLT(e, EPS7)) || ABSLT(d - e, 2.0E-7)) *odd = 1;
    return e;
}

FN real wallC64(const World* w, ulong2 n, Cell c, int alongZ, real a, real b, real across0, real across1, int ly, int hy, real d, int* odd) {
    int up = POS(d);
    int from = up ? HI7(b) : LO7(a), to = up ? high64(b + d) : low64(a + d);
    return stopC(wallAhead(w, n, c, alongZ, up, LO7(across0), HI7(across1), ly, hy, from, to), up ? b : a, d, odd);
}

#define TINY(d) (NONZERO(d) && ABSLT(d, EPS7))

FN int stepless(ulong2 n, Cell c, uint cols, real from, real y, real moved) {
    int rises = POS(y);
    if (rises && (moved != y || !LT(y, 1.0))) return 0;
#ifdef V1204
    if (NEG(y) && NONZERO(moved)) return 0;
    int open = 1;
#else
    int open = rises;
#endif
    real foot = rises ? from : from + moved;
    int f = low64(foot);
    if ((f & 63) || edge(f) != foot) return 0;
    int top = (f >> 6) - c.y + 3;
    if (top > 5 || (n.x & ~n.y & stack(cols, 0, top))) return 0;
    return !open || (n.x & stack(cols, top, top)) == 0UL;
}

FN int quickC(const World* w, P* p, real x, real y, real z, real* r) {
    int x0 = low64(NEG(x) ? p->ax + x : p->ax), y0 = low64(NEG(y) ? p->ay + y : p->ay), z0 = low64(NEG(z) ? p->az + z : p->az);
    int x1 = ifloor(POS(x) ? p->bx + x : p->bx), y1 = ifloor(POS(y) ? p->by + y : p->by), z1 = ifloor(POS(z) ? p->bz + z : p->bz);
    Cell c;
    c.x = x0 >> 6; c.y = y0 >> 6; c.z = z0 >> 6;
    if (x1 - c.x > 2 || z1 - c.z > 2 || y1 - c.y > 4) return 0;
    ulong2 n = nearAt(w, c.x, c.y, c.z);
    if (around(n) & NOVER) return 0;
    p->crossed = marksOf(n);
    uint reach = columns(span(0, x1 - c.x), span(0, z1 - c.z));
    if ((n.x & stack(reach, 0, y1 - c.y + 1)) == 0UL) return 1;
    if (TINY(x) || TINY(y) || TINY(z)) return 0;
    real ay = p->ay, by = p->by;
    int odd = 0;
    if (NONZERO(y)) {
        int lx = LO7(p->ax), hx = HI7(p->bx), lz = LO7(p->az), hz = HI7(p->bz);
        uint cols = footprint(c, lx, hx, lz, hz);
        if (POS(y)) r[1] = stopC(roofOver(w, n, c, cols, lx, hx, lz, hz, HI7(by), high64(by + y)), by, y, &odd);
        else r[1] = stopC(floorUnder(w, n, c, cols, lx, hx, lz, hz, LO7(ay), low64(ay + y)), ay, y, &odd);
        ay += r[1]; by += r[1];
    }
    int ly = LO7(ay), hy = HI7(by);
    if (LT(dabs(x), dabs(z))) {
        r[2] = wallC64(w, n, c, 1, p->az, p->bz, p->ax, p->bx, ly, hy, z, &odd);
        if (NONZERO(x)) r[0] = wallC64(w, n, c, 0, p->ax, p->bx, p->az + r[2], p->bz + r[2], ly, hy, x, &odd);
    } else if (NONZERO(x)) {
        r[0] = wallC64(w, n, c, 0, p->ax, p->bx, p->az, p->bz, ly, hy, x, &odd);
        if (NONZERO(z)) r[2] = wallC64(w, n, c, 1, p->az, p->bz, p->ax + r[0], p->bx + r[0], ly, hy, z, &odd);
    }
    if (!odd && ((x == r[0] && z == r[2]) || !(p->ground || (NE(y, r[1]) && NEG(y))) || stepless(n, c, reach, p->ay, y, r[1]))) return 1;
    r[0] = x; r[1] = y; r[2] = z;
    return 0;
}

FN int supportUnder(const World* w, P* p, real sx, real sz) {
    real ax = p->ax + sx, ay = p->ay - 1.0E-6, az = p->az + sz, bx = p->bx + sx, by = p->ay, bz = p->bz + sz;
    Grid g = gridOf(ax, ay, az, bx, by, bz);
    int x0 = g.x0 >> 6, y0 = g.y0 >> 6, z0 = g.z0 >> 6, x1 = ifloor(bx), y1 = ifloor(by), z1 = ifloor(bz), found = 0;
    ulong2 n = nearAt(w, x0, y0, z0);
    real best = 0.0;
    for (ulong o = (around(n) & NOVER) ? stack(columns(span(0, x1 - x0), span(0, z1 - z0)), 0, y1 - y0 + 1) : n.x & stack(columns(span(0, x1 - x0), span(0, z1 - z0)), 0, y1 - y0 + 1); o; o &= o - 1UL) {
        int bit = 63 - (int) clz(o & (0UL - o)), layer = bit / 9, flat = bit - layer * 9, row = (flat * 11) >> 5;
        int x = x0 + flat - row * 3, y = y0 + layer - 1, z = z0 + row;
        if (!touchesC(w, &g, cellAt(w, x, y, z), x, y, z)) continue;
        real cx = (real) x + 0.5 - p->x, cy = (real) y + 0.5 - p->ay, cz = (real) z + 0.5 - p->z;
        real d = cx * cx + cy * cy + cz * cz;
        if (!found || LE(d, best)) { best = d; found = 1; p->gx = x; p->gy = y; p->gz = z; }
    }
    return found;
}

#ifdef V1204
FN void boxC(const World* w, P* p, List* o, real ax, real ay, real az, real bx, real by, real bz, real x, real y, real z, real* r) {
    gatherC(w, p, o, ax + rmin(x, 0.0), ay + rmin(y, 0.0), az + rmin(z, 0.0), bx + rmax(x, 0.0), by + rmax(y, 0.0), bz + rmax(z, 0.0), 0);
    p->crossed |= o->near;
    slideC(w, o, ax, ay, az, bx, by, bz, x, y, z, r);
}
FN void pushC(const World* w, P* p, List* o, real atX, real atY, real atZ, real x, real y, real z, real* r) {
    boxC(w, p, o, p->ax + atX, p->ay + atY, p->az + atZ, p->bx + atX, p->by + atY, p->bz + atZ, x, y, z, r);
}
FN void collideC(const World* w, P* p, real x, real y, real z, real* r) {
    List o;
    r[0] = x; r[1] = y; r[2] = z;
    p->crossed = -1;
    if (x * x + y * y + z * z == 0.0 || quickC(w, p, x, y, z, r)) return;
    p->crossed = 0;
    pushC(w, p, &o, 0.0, 0.0, 0.0, x, y, z, r);
    if ((x == r[0] && z == r[2]) || !(p->ground || (NE(y, r[1]) && NEG(y)))) return;
    real was[3] = {r[0], r[1], r[2]};
    real step = (real) STEPF;
    pushC(w, p, &o, 0.0, 0.0, 0.0, x, step, z, r);
    real best[3] = {r[0], r[1], r[2]};
    boxC(w, p, &o, p->ax + rmin(x, 0.0), p->ay, p->az + rmin(z, 0.0), p->bx + rmax(x, 0.0), p->by, p->bz + rmax(z, 0.0), 0.0, step, 0.0, r);
    real up = r[1];
    if (LT(up, step)) {
        pushC(w, p, &o, 0.0, up, 0.0, x, 0.0, z, r);
        if (r[0] * r[0] + r[2] * r[2] > best[0] * best[0] + best[2] * best[2]) { best[0] = r[0]; best[1] = r[1] + up; best[2] = r[2]; }
    }
    if (best[0] * best[0] + best[2] * best[2] > was[0] * was[0] + was[2] * was[2]) {
        pushC(w, p, &o, best[0], best[1], best[2], 0.0, -best[1] + y, 0.0, r);
        r[0] += best[0]; r[1] += best[1]; r[2] += best[2];
        return;
    }
    r[0] = was[0]; r[1] = was[1]; r[2] = was[2];
}
#else

FN float nextHeight(const World* w, const List* o, real ay, float taken, float last) {
    float best = -1.0F;
    for (int q = 0; q < o->n; q++) {
        real y0 = edge(o->b[q].y0), y1 = edge(o->b[q].y1);
        int grain = o->g[q];
        real bottom = grain > 0 ? (real) ifloor(y0) : 0.0;
        for (int e = -2; e <= (grain > 0 ? grain : -1); e++) {
            real top = e < 0 ? (e == -2 ? y0 : y1) : bottom + (real) e / (real) grain;
            float f = (float) (top - ay);
            if (f < 0.0F || f == taken || f > STEPF || f <= last) continue;
            if (best < 0.0F || f < best) best = f;
        }
    }
    return best;
}
FN void collideC(const World* w, P* p, real x, real y, real z, real* r) {
    List o;
    r[0] = x; r[1] = y; r[2] = z;
    p->crossed = -1;
    if (x * x + y * y + z * z == 0.0 || quickC(w, p, x, y, z, r)) return;
    gatherC(w, p, &o, p->ax + rmin(x, 0.0), p->ay + rmin(y, 0.0), p->az + rmin(z, 0.0), p->bx + rmax(x, 0.0), p->by + rmax(y, 0.0), p->bz + rmax(z, 0.0), 0);
    p->crossed = o.near;
    slideC(w, &o, p->ax, p->ay, p->az, p->bx, p->by, p->bz, x, y, z, r);
    int landed = NE(y, r[1]) && NEG(y);
    if (!(landed || p->ground) || (x == r[0] && z == r[2])) return;
    real f[3] = {r[0], r[1], r[2]};
    real ay = p->ay, by = p->by;
    if (landed) { ay += f[1]; by += f[1]; }
    gatherC(w, p, &o, p->ax + rmin(x, 0.0), landed ? ay : ay + (real) -1.0E-5F, p->az + rmin(z, 0.0), p->bx + rmax(x, 0.0), by + (real) STEPF, p->bz + rmax(z, 0.0), 0);
    p->crossed |= o.near;
    real reach = f[0] * f[0] + f[2] * f[2];
    for (float h = nextHeight(w, &o, ay, (float) f[1], -1.0F); h >= 0.0F; h = nextHeight(w, &o, ay, (float) f[1], h)) {
        slideC(w, &o, p->ax, ay, p->az, p->bx, by, p->bz, x, (real) h, z, r);
        if (r[0] * r[0] + r[2] * r[2] > reach) { r[1] -= p->ay - ay; return; }
    }
    r[0] = f[0]; r[1] = f[1]; r[2] = f[2];
}
#endif

FN real ownHeight(const World* w, int c) {
    int m = w->kmeta[c];
    int amount = w->kinds[c] != 0UL || m == 0 || m >= 8 ? 8 : 8 - m;
    return (real) fdivide((float) amount, 9.0F);
}
FN real fluidHeight(const World* w, int c, int above) { return (w->kflags[above] & w->kflags[c] & (K_WATER | K_LAVA)) ? 1.0 : ownHeight(w, c); }
FN real topOf(const World* w, int c, int x, int y, int z) {
    real h = fluidHeight(w, c, cellAt(w, x, y + 1, z));
#ifdef V263
    return (real) y + h;
#else
    return (real) ((float) y + (float) h);
#endif
}

FN int touchesLava(const World* w, const P* p) {
    int x0 = ifloor(p->ax + 0.001), y0 = ifloor(p->ay + 0.001), z0 = ifloor(p->az + 0.001), x1 = iceil(p->bx - 0.001), y1 = iceil(p->by - 0.001), z1 = iceil(p->bz - 0.001);
    for (int x = x0; x < x1; x++) for (int y = y0; y < y1; y++) for (int z = z0; z < z1; z++) {
        int c = cellAt(w, x, y, z);
        if ((w->kflags[c] & K_LAVA) && GE((real) y + fluidHeight(w, c, cellAt(w, x, y + 1, z)), p->ay)) return 1;
    }
    return 0;
}

#ifdef V263
#define LEAST_FLOW SAME5
#define LEAST_LENGTH SAME5
#else
#define LEAST_FLOW 4.9406564584124654e-324
#ifdef V1204
#define LEAST_LENGTH 1.0E-4
#else
#define LEAST_LENGTH SAME5
#endif
#endif

FN void unitFlow(real* f) {
    real length = sqrt(f[0] * f[0] + f[1] * f[1] + f[2] * f[2]);
    if (length < LEAST_LENGTH) { f[0] = 0.0; f[1] = 0.0; f[2] = 0.0; }
    else { f[0] /= length; f[1] /= length; f[2] /= length; }
}
FN int wallC(const World* w, int x, int y, int z, int side) { int f = flagsAt(w, x, y, z); return (f & K_STURDY_N << side) != 0 && !(f & K_WATER); }

FN void flowC(const World* w, int c, int x, int y, int z, real* f) {
    real sx = 0.0, sz = 0.0;
    float own = (float) ownHeight(w, c);
    for (int i = 0; i < 4; i++) {
        int hx = i == 1 ? 1 : (i == 3 ? -1 : 0), hz = i == 0 ? -1 : (i == 2 ? 1 : 0);
        int b = cellAt(w, x + hx, y, z + hz), bf = w->kflags[b];
        if (bf & K_LAVA) continue;
        float drop = 0.0F;
        if (bf & K_WATER) drop = own - (float) ownHeight(w, b);
        else if (!(bf & K_BLOCKS)) {
            int l = cellAt(w, x + hx, y - 1, z + hz);
            if (w->kflags[l] & K_WATER) { float lower = (float) ownHeight(w, l) - 0.8888889F; drop = own - lower; }
        }
        if (drop != 0.0F) { sx += (real) ((float) hx * drop); sz += (real) ((float) hz * drop); }
    }
    f[0] = sx; f[1] = 0.0; f[2] = sz;
    if ((w->kflags[c] & K_PLAINWATER) && w->kmeta[c] >= 8) {
        for (int i = 0; i < 4; i++) {
            int hx = i == 1 ? 1 : (i == 3 ? -1 : 0), hz = i == 0 ? -1 : (i == 2 ? 1 : 0);
            if (wallC(w, x + hx, y, z + hz, i) || wallC(w, x + hx, y + 1, z + hz, i)) { unitFlow(f); f[1] -= 6.0; break; }
        }
    }
    unitFlow(f);
}

FN real eyesC(const P* p) {
    real e = p->ay + (real) (p->low ? 1.27F : 1.62F);
#ifdef V1204
    e -= (real) 0.11111111F;
#endif
    return e;
}

FN int wadeC(const World* w, P* p, int near) {
    p->water = 0;
    p->depth = 0.0;
    if (!(near & K_WATER)) return 0;
    real ay = p->ay + 0.001;
#ifdef V263
    real feet = p->ay;
#else
    real feet = p->ay + 0.001;
#endif
    real eyes = eyesC(p);
    int wet = 0, count = 0;
    int x0 = ifloor(p->ax + 0.001), y0 = ifloor(ay), z0 = ifloor(p->az + 0.001), x1 = iceil(p->bx - 0.001), y1 = iceil(p->by - 0.001), z1 = iceil(p->bz - 0.001);
    int fxc = ifloor(p->x), fzc = ifloor(p->z);
    real fx = 0.0, fy = 0.0, fz = 0.0;
    for (int x = x0; x < x1; x++) for (int y = y0; y < y1; y++) for (int z = z0; z < z1; z++) {
        int c = cellAt(w, x, y, z);
        if (!(w->kflags[c] & K_WATER)) continue;
        real top = topOf(w, c, x, y, z);
        if (top < ay) continue;
        if (x == fxc && z == fzc && eyes >= (real) y && eyes <= top) wet = 1;
        p->depth = rmax(top - feet, p->depth);
        real f[3];
        flowC(w, c, x, y, z, f);
        if (p->depth < 0.4) { f[0] *= p->depth; f[1] *= p->depth; f[2] *= p->depth; }
        fx += f[0]; fy += f[1]; fz += f[2];
        count++;
    }
    if (count == 0) return 0;
    p->water = 1;
    p->fall = 0.0F;
    if (fx * fx + fy * fy + fz * fz < LEAST_FLOW) return wet;
    real share = 1.0 / (real) count;
    fx = fx * share * 0.014; fy = fy * share * 0.014; fz = fz * share * 0.014;
    real length = sqrt(fx * fx + fy * fy + fz * fz);
    if (dabs(p->mx) < 0.003 && dabs(p->mz) < 0.003 && length < 0.0045000000000000005) {
        if (length < LEAST_LENGTH) { fx = 0.0; fy = 0.0; fz = 0.0; }
        else { fx = fx / length * 0.0045000000000000005; fy = fy / length * 0.0045000000000000005; fz = fz / length * 0.0045000000000000005; }
    }
    p->mx += fx; p->my += fy; p->mz += fz;
    return wet;
}

FN void soakC(const World* w, P* p, int near) {
#ifdef V263
    p->eyes = wadeC(w, p, near);
#else
    p->eyes = 0;
    wadeC(w, p, near);
    if (!(near & K_WATER)) return;
    real eye = eyesC(p);
    int x = ifloor(p->x), y = ifloor(eye), z = ifloor(p->z), c = cellAt(w, x, y, z);
    p->eyes = (w->kflags[c] & K_WATER) && topOf(w, c, x, y, z) > eye;
#endif
}

FN void groundC(P* p) { p->gx = ifloor(p->x); p->gy = ifloor(p->ay - BELOW_LEGACY); p->gz = ifloor(p->z); }
FN void findGround(const World* w, P* p) {
    int m = p->medium;
    if (m & M_LEFT) { p->gx = ifloor(p->x) + (m >> SH_LX & 7) - 3; p->gy = ifloor(p->ay) + (m >> SH_LY & 7) - 3; p->gz = ifloor(p->z) + (m >> SH_LZ & 7) - 3; return; }
    if (p->known) return;
    if (!supportUnder(w, p, 0.0, 0.0)) groundC(p);
}
FN void supportC(const World* w, P* p, real dx, real dz) {
    p->known = supportUnder(w, p, 0.0, 0.0);
    if (p->known) return;
    int x = ifloor(p->x), y = ifloor(p->ay), z = ifloor(p->z);
    if (supportUnder(w, p, -dx, -dz)) {
        int ox = p->gx - x + 3, oy = p->gy - y + 3, oz = p->gz - z + 3;
        if (((ox | oy | oz) & ~7) == 0) p->medium |= M_LEFT | ox << SH_LX | oz << SH_LZ | oy << SH_LY;
        return;
    }
    groundC(p);
}

FN int belowC(const World* w, const P* p) {
    int y = ifloor(p->ay - BELOW_LEGACY);
    if (!p->ground) return flagsAt(w, ifloor(p->x), y, ifloor(p->z));
    int g = flagsAt(w, p->gx, p->gy, p->gz);
    return (g & K_FENCE) ? g : flagsAt(w, p->gx, y, p->gz);
}

FN int climbsC(const World* w, const P* p) {
    int x = ifloor(p->x), y = ifloor(p->ay), z = ifloor(p->z), c = cellAt(w, x, y, z), f = w->kflags[c];
    if (f & K_LADDER) return 1;
    if (!(f & K_HATCH)) return 0;
    int under = cellAt(w, x, y - 1, z);
    return (w->kflags[under] & K_RUNGS) && w->kmeta[under] == (w->kmeta[c] & 3) + 2;
}

FN int touchesOther(const World* w, P* p) {
    int x1 = ifloor(p->bx), y1 = ifloor(p->by), z1 = ifloor(p->bz);
    for (int x = ifloor(p->ax); x <= x1; x++) for (int y = ifloor(p->ay); y <= y1; y++) for (int z = ifloor(p->az); z <= z1; z++)
        if (flagsAt(w, x, y, z) & K_OTHER) return 1;
    if (!p->ground) return 0;
    findGround(w, p);
    return ((flagsAt(w, p->gx, p->gy, p->gz) | flagsAt(w, p->gx, ifloor(p->ay - BELOW_PUSH), p->gz)) & K_OTHER) != 0;
}

FN void cellsC(const World* w, P* p, int x0, int y0, int z0, int x1, int y1, int z1) {
    for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
        int f = flagsAt(w, x, y, z);
        if (f & K_OTHER) REFUSE(p);
        else if (f & K_HONEY) {
            p->slides |= p->ay <= (real) y + 0.9375 - EPS7
                    && (dabs((real) x + 0.5 - p->x) + EPS7 > 0.4375 + HALFW || dabs((real) z + 0.5 - p->z) + EPS7 > 0.4375 + HALFW);
        } else if (f & K_WEB) { p->web = 1; p->fall = 0.0F; }
    }
}
FN void crossesC(const World* w, P* p, real ax, real ay, real az, real bx, real by, real bz) {
    cellsC(w, p, ifloor(ax + SAME5), ifloor(ay + SAME5), ifloor(az + SAME5), ifloor(bx - SAME5), ifloor(by - SAME5), ifloor(bz - SAME5));
}

FN void slowDownC(const World* w, P* p) {
    int slow = flagsAt(w, ifloor(p->x), ifloor(p->ay), ifloor(p->z));
    if (!(slow & (K_SOUL | K_HONEY | K_PLAINWATER)))
        slow = p->ground ? flagsAt(w, p->gx, ifloor(p->ay - BELOW_PUSH), p->gz) : flagsAt(w, ifloor(p->x), ifloor(p->ay - BELOW_PUSH), ifloor(p->z));
    if (slow & K_OTHER) REFUSE(p);
    if (slow & (K_SOUL | K_HONEY)) { p->medium |= M_SOUL; p->mx *= (real) 0.4F; p->mz *= (real) 0.4F; }
}

FN void dragC(const World* w, P* p) {
    if (p->ground && !p->sneak && ABSLT(p->my, 0.1) && (belowC(w, p) & K_SLIME)) {
        real slow = 0.4 + dabs(p->my) * 0.2;
        p->mx *= slow; p->mz *= slow;
    }
}

FN void honeySlide(P* p) {
#ifdef V1204
    if (p->my >= -0.08) return;
    if (p->my < -0.13) { real slow = -0.05 / p->my; p->mx *= slow; p->mz *= slow; }
    p->my = -0.05;
#else
    real fall = p->my / DRAGF + 0.08;
    if (fall >= -0.08) return;
    if (fall < -0.13) { real slow = -0.05 / fall; p->mx *= slow; p->mz *= slow; }
    p->my = (-0.05 - 0.08) * DRAGF;
#endif
    p->fall = 0.0F;
}

FN int softC(const World* w, const P* p, real dx, real dz) {
    float rad = p->yaw * DEG;
    real s = sinC(w, rad), c = cosC(w, rad);
    real gx = (real) p->ms * c - (real) p->mf * s, gz = (real) p->mf * c + (real) p->ms * s;
    real a = gx * gx + gz * gz, b = dx * dx + dz * dz;
    if (a < SAME5 || b < SAME5) return 0;
    real q = (gx * dx + gz * dz) / sqrt(a * b);
    return q > SOFT_COS && q <= 1.0;
}

FN int dropsC(const World* w, P* p, real x, real down, real z) {
#if defined(V263)
    return clearC(w, p, p->ax + EPS7 + x, p->ay + down - EPS7, p->az + EPS7 + z, p->bx - EPS7 + x, p->ay, p->bz - EPS7 + z);
#elif defined(V1204)
    return clearC(w, p, p->ax + x, p->ay + down, p->az + z, p->bx + x, p->by + down, p->bz + z);
#else
    return clearC(w, p, p->ax + x, p->ay + down - SAME5, p->az + z, p->bx + x, p->ay, p->bz + z);
#endif
}

FN int fitsC(const World* w, P* p, float height) {
    return clearC(w, p, p->ax + EPS7, p->ay + EPS7, p->az + EPS7, p->bx - EPS7, p->ay + (real) height - EPS7, p->bz - EPS7);
}

FN int differs(real a, real b) { return !ABSLT(b - a, SAME5); }

FN void moveC(const World* w, P* p, real x, real y, real z) {
    if (p->web) {
        p->web = 0;
        x *= 0.25; y *= (real) 0.05F; z *= 0.25;
        p->mx = 0.0; p->my = 0.0; p->mz = 0.0;
    }
    if (p->sneak && !(y > 0.0) && (p->ground || (p->fall < STEPF && !dropsC(w, p, 0.0, (real) (p->fall - STEPF), 0.0)))) {
        const real down = (real) -STEPF;
        while (NONZERO(x) && dropsC(w, p, x, down, 0.0)) x = sneakStep(x);
        while (NONZERO(z) && dropsC(w, p, 0.0, down, z)) z = sneakStep(z);
        while (NONZERO(x) && NONZERO(z) && dropsC(w, p, x, down, z)) { x = sneakStep(x); z = sneakStep(z); }
    }
    real r[3];
    collideC(w, p, x, y, z, r);
    real dx = r[0], dy = r[1], dz = r[2];
    real ax = p->ax, ay = p->ay, az = p->az, bx = p->bx, by = p->by, bz = p->bz;
    real moved = dx * dx + dy * dy + dz * dz;
#ifdef V1204
    int arrives = moved > EPS7;
#else
    int arrives = moved > EPS7 || x * x + y * y + z * z - moved < EPS7;
#endif
    if (arrives) placeC(p, p->x + dx, p->ay + dy, p->z + dz);
    int wallX = differs(x, dx), wallZ = differs(z, dz);
    p->colh = wallX || wallZ;
    p->colv = NE(y, dy);
    p->ground = p->colv && NEG(y);
    if (p->colh && softC(w, p, dx, dz)) p->medium |= M_SOFT;
    p->known = 0;
    if (p->ground) supportC(w, p, dx, dz);
    if (!p->water && (p->crossed & K_WATER)) {
#ifdef V263
        soakC(w, p, p->crossed);
#else
        wadeC(w, p, p->crossed);
#endif
    }
    if ((p->crossed & K_LAVA) && touchesLava(w, p)) REFUSE(p);
#ifdef V263
    if (NEG(dy) && !p->water) p->fall = (float) ((real) p->fall - dy);
#else
    if (NEG(dy)) p->fall -= (float) dy;
#endif
    if (p->ground) p->fall = 0.0F;
    if (wallX) p->mx = -p->mx * 0.0;
    if (wallZ) p->mz = -p->mz * 0.0;
    if (p->colv) {
#ifdef V263
        real bounce = 0.0;
        if (p->ground && !p->sneak && -p->my > GRAV) { int k = belowC(w, p); bounce = (k & K_SLIME) ? 1.0 : (k & K_BED) ? 0.75 : 0.0; }
        if (bounce > 0.0) { real share = dy / p->my; p->my = (share * GRAV - p->my) * (1.0 + share * (DRAGF - 1.0)) * bounce; }
        else p->my = 0.0;
#else
        int k = p->sneak ? 0 : belowC(w, p);
        if (!(k & (K_SLIME | K_BED))) p->my = 0.0;
        else if (NEG(p->my)) p->my = (k & K_SLIME) ? -p->my : -p->my * (real) 0.66F;
#endif
    }
#ifdef V1204
    dragC(w, p);
    if (p->crossed & K_WEB) {
        cellsC(w, p, ifloor(p->ax + EPS7), ifloor(p->ay + EPS7), ifloor(p->az + EPS7), ifloor(p->bx - EPS7), ifloor(p->by - EPS7), ifloor(p->bz - EPS7));
        if (p->slides && !p->ground) honeySlide(p);
    }
#endif
    slowDownC(w, p);
#ifdef V263
    if (p->crossed & K_WEB) {
        int zFirst = LT(dabs(x), dabs(z));
        crossesC(w, p, ax, ay + rmin(dy, 0.0), az, bx, by + rmax(dy, 0.0), bz);
        ay += dy; by += dy;
        real x0 = ax + rmin(dx, 0.0), x1 = bx + rmax(dx, 0.0), z0 = az + rmin(dz, 0.0), z1 = bz + rmax(dz, 0.0);
        if (zFirst) { crossesC(w, p, ax, ay, z0, bx, by, z1); crossesC(w, p, x0, ay, az + dz, x1, by, bz + dz); }
        else { crossesC(w, p, x0, ay, az, x1, by, bz); crossesC(w, p, ax + dx, ay, z0, bx + dx, by, z1); }
    }
#endif
}

#if !defined(V263) && !defined(V1204)
FN real inCell(real v, int cell) { real lo = (real) ((float) cell + 1.0E-5F); return v < lo ? lo : rmin(v, (real) cell + 1.0 - SAME5); }
FN real frac(real v) { return v - floor(v); }
FN int faceC(real* at, real d, int cell, real a, real db, real b, int cellB, real dc, real c, int cellC) {
    if (!(d > EPS7 || d < -EPS7)) return 0;
    real t = ((real) (d > 0.0 ? cell : cell + 1) - a) / d;
    real atB = b + t * db, atC = c + t * dc;
    if (!(0.0 < t && t < *at && (real) cellB - EPS7 < atB && atB < (real) (cellB + 1) + EPS7 && (real) cellC - EPS7 < atC && atC < (real) (cellC + 1) + EPS7)) return 0;
    *at = t;
    return 1;
}
FN void passC(const World* w, P* p, real dx, real dy, real dz) {
    real length = sqrt(dx * dx + dy * dy + dz * dz);
    real ux = dx / length * 1.0E-7, uy = dy / length * 1.0E-7, uz = dz / length * 1.0E-7;
    real lowX = p->ax + SAME5, lowY = p->ay + SAME5, lowZ = p->az + SAME5;
    real wide = p->bx - SAME5 - lowX, high = p->by - SAME5 - lowY, deep = p->bz - SAME5 - lowZ;
    real ax = lowX - dx - ux, ay = lowY - dy - uy, az = lowZ - dz - uz;
    real wayX = lowX + ux - ax, wayY = lowY + uy - ay, wayZ = lowZ + uz - az;
    int x = ifloor(ax), y = ifloor(ay), z = ifloor(az);
    int sx = wayX == 0.0 ? 0 : wayX > 0.0 ? 1 : -1, sy = wayY == 0.0 ? 0 : wayY > 0.0 ? 1 : -1, sz = wayZ == 0.0 ? 0 : wayZ > 0.0 ? 1 : -1;
    const real MOST = 1.7976931348623157e308;
    real stepX = sx == 0 ? MOST : (real) sx / wayX, stepY = sy == 0 ? MOST : (real) sy / wayY, stepZ = sz == 0 ? MOST : (real) sz / wayZ;
    real atX = stepX * (sx > 0 ? 1.0 - frac(ax) : frac(ax)), atY = stepY * (sy > 0 ? 1.0 - frac(ay) : frac(ay)), atZ = stepZ * (sz > 0 ? 1.0 - frac(az) : frac(az));
    for (int n = 0; n <= 16 && (atX <= 1.0 || atY <= 1.0 || atZ <= 1.0); n++) {
        if (atX < atY && atX < atZ) { x += sx; atX += stepX; }
        else if (atX >= atY && atY < atZ) { y += sy; atY += stepY; }
        else { z += sz; atZ += stepZ; }
        real at = 1.0;
        int hit = faceC(&at, wayX, x, ax, wayY, ay, y, wayZ, az, z);
        hit |= faceC(&at, wayY, y, ay, wayZ, az, z, wayX, ax, x);
        hit |= faceC(&at, wayZ, z, az, wayX, ax, x, wayY, ay, y);
        if (!hit) continue;
        cellsC(w, p, x, y, z, ifloor(inCell(ax + at * wayX, x) + wide), ifloor(inCell(ay + at * wayY, y) + high), ifloor(inCell(az + at * wayZ, z) + deep));
    }
}
#endif

FN void touchC(const World* w, P* p, real fx, real fy, real fz) {
#ifdef V263
    dragC(w, p);
    if (p->slides && !p->ground) honeySlide(p);
#elif !defined(V1204)
    dragC(w, p);
    real dx = p->x - fx, dy = p->ay - fy, dz = p->z - fz;
    int near = nearBox(w, ifloor(p->ax - rmax(dx, 0.0)), ifloor(p->ay - rmax(dy, 0.0)), ifloor(p->az - rmax(dz, 0.0)),
            ifloor(p->bx - rmin(dx, 0.0)), ifloor(p->by - rmin(dy, 0.0)), ifloor(p->bz - rmin(dz, 0.0)));
    if (!(near & K_WEB)) return;
    crossesC(w, p, p->ax, p->ay, p->az, p->bx, p->by, p->bz);
    if (dx * dx + dy * dy + dz * dz >= (real) (0.99999F * 0.99999F)) passC(w, p, dx, dy, dz);
    if (p->slides && !p->ground) honeySlide(p);
#endif
}

FN void thrustC(const World* w, P* p, float speed) {
    real sx = p->ms, sz = p->mf, length = sx * sx + sz * sz;
    if (length < EPS7) return;
    if (length > 1.0) { length = sqrt(length); sx /= length; sz /= length; }
    sx *= (real) speed; sz *= (real) speed;
    float rad = p->yaw * DEG;
    real s = sinC(w, rad), c = cosC(w, rad);
    p->mx += sx * c - sz * s;
    p->mz += sz * c + sx * s;
}

FN int freeC(const World* w, P* p, real dx, real dy, real dz) {
    real ax = p->ax + dx, ay = p->ay + dy, az = p->az + dz, bx = p->bx + dx, by = p->by + dy, bz = p->bz + dz;
    if (!clearC(w, p, ax, ay, az, bx, by, bz)) return 0;
#ifdef V263
    int x1 = ifloor(bx), y1 = ifloor(by), z1 = ifloor(bz);
#else
    int x1 = iceil(bx) - 1, y1 = iceil(by) - 1, z1 = iceil(bz) - 1;
#endif
    for (int x = ifloor(ax); x <= x1; x++) for (int y = ifloor(ay); y <= y1; y++) for (int z = ifloor(az); z <= z1; z++)
        if (flagsAt(w, x, y, z) & (K_WATER | K_LAVA)) return 0;
    return 1;
}

FN void swimC(const World* w, P* p) {
    int falling = p->my <= 0.0;
    real oldY = p->ay;
    p->medium = M_WATER | (p->web ? M_WEB : 0);
    thrustC(w, p, 0.02F);
    moveC(w, p, p->mx, p->my, p->mz);
    if (p->colh && climbsC(w, p)) p->my = 0.2;
    real drag = p->sprint ? (real) 0.9F : (real) 0.8F;
    p->mx *= drag; p->my *= (real) 0.8F; p->mz *= drag;
    if (!p->sprint) {
        real sink = 0.08 / 16.0;
        if (falling && dabs(p->my - 0.005) >= 0.003 && dabs(p->my - sink) < 0.003) p->my = -0.003;
        else p->my -= sink;
    }
    if (p->colh && freeC(w, p, p->mx, p->my + (real) 0.6F - p->ay + oldY, p->mz)) p->my = (real) 0.3F;
}

FN void travelC(const World* w, P* p, int jumping, int near) {
    int medium = p->web ? M_WEB : 0;
    float speed, drag;
    if (p->ground) {
        findGround(w, p);
        float slip = w->kslip[cellAt(w, p->gx, ifloor(p->ay - BELOW_PUSH), p->gz)];
        int sp = p->amp & 255, sl = p->amp >> 8 & 255;
        if (sp > 15) sp = 15;
        if (sl > 15) sl = 15;
        drag = slip * 0.91F;
        float cube = slip * slip;
        cube = cube * slip;
        speed = w->speed[(p->sprint * 16 + sp) * 16 + sl] * fdivide(0.21600002F, cube);
    } else {
        drag = 0.91F;
        speed = p->sprint ? w->speed[512] : 0.02F;
    }
    thrustC(w, p, speed);
    if ((near & (K_LADDER | N_HATCH)) && climbsC(w, p)) {
        medium |= M_LADDER;
        p->fall = 0.0F;
        p->mx = rmax(-LADDERV, rmin(LADDERV, p->mx));
        p->mz = rmax(-LADDERV, rmin(LADDERV, p->mz));
        p->my = rmax(p->my, -LADDERV);
        if (NEG(p->my) && p->sneak) p->my = 0.0;
    }
    p->medium = medium;
    moveC(w, p, p->mx, p->my, p->mz);
    if ((p->colh || jumping) && climbsC(w, p)) p->my = 0.2;
    p->my = (p->my - GRAV) * DRAGF;
    p->mx *= (real) drag;
    p->mz *= (real) drag;
}

FN int stickyC(const World* w, P* p) {
    if (flagsAt(w, ifloor(p->x), ifloor(p->ay), ifloor(p->z)) & K_HONEY) return 1;
    if (p->ground) { findGround(w, p); return (flagsAt(w, p->gx, ifloor(p->ay - BELOW_PUSH), p->gz) & K_HONEY) != 0; }
    return (flagsAt(w, ifloor(p->x), ifloor(p->ay - BELOW_PUSH), ifloor(p->z)) & K_HONEY) != 0;
}
FN void jumpC(const World* w, P* p) {
    float power = 0.42F;
    if (stickyC(w, p)) power *= 0.5F;
    int boost = p->amp >> 16 & 255;
    if (boost > 0) { float more = 0.1F * (float) boost; power += more; }
#ifdef V1204
    p->my = (real) power;
#else
    p->my = rmax((real) power, p->my);
#endif
    if (p->sprint) {
        float rad = p->yaw * DEG;
#ifdef V1204
        float a = -sinC(w, rad) * 0.2F, b = cosC(w, rad) * 0.2F;
        p->mx += (real) a; p->mz += (real) b;
#else
        p->mx += (real) -sinC(w, rad) * 0.2;
        p->mz += (real) cosC(w, rad) * 0.2;
#endif
    }
}

FN void sprintC(P* p, int keys, int forward, int wasSneak, int wasForward, int crouching, int under) {
    int window = p->toggle > 0 ? p->toggle - 1 : 0, key = (keys & SPRINT_) != 0;
#ifdef V263
    int shallow = p->water && !under;
    if (wasSneak || (keys & S_)) window = 0;
    if (!p->sprint && forward > 0 && !shallow && (!crouching || under)) {
        if (!wasForward) { if (window > 0) p->sprint = 1; else window = 7; }
        if (key) p->sprint = 1;
    }
    if (p->sprint && (forward <= 0 || shallow || (p->colh && !(p->medium & M_SOFT)))) p->sprint = 0;
#else

    int able = !p->sprint && (under ? forward > 0 : forward > 0 && !crouching);
    if (wasSneak) window = 0;
    if (able) {
        if ((p->ground || under) && !wasSneak && !wasForward) { if (window <= 0 && !key) window = 7; else p->sprint = 1; }
        if ((!p->water || under) && key) p->sprint = 1;
    }
    if (p->sprint && (forward <= 0 || (p->water && !under) || (p->colh && !(p->medium & M_SOFT)))) p->sprint = 0;
#endif
    p->toggle = window;
    p->left = 0;
}

FN void refuseC(P* p) { REFUSE(p); p->mx = 0.0; p->my = 0.0; p->mz = 0.0; p->sprint = 0; p->ground = 0; }

FN void tick(const World* w, P* p, int keys) {
    int near = nearPlayer(w, p);
    if ((p->medium & M_REFUSED) || ((near & K_LAVA) && touchesLava(w, p)) || ((near & K_WEB) && touchesOther(w, p))) { refuseC(p); return; }
    int under = (p->medium & M_EYES) != 0;
    soakC(w, p, near);
    if (p->sprint && under && (flagsAt(w, ifloor(p->x), ifloor(p->ay), ifloor(p->z)) & K_WATER)) { refuseC(p); return; }
    int wasSneak = p->psneak;
    if (p->stand < 0) p->stand = fitsC(w, p, 1.8F);
    int stands = p->stand;
    int crouching = (wasSneak || !stands) && (stands || fitsC(w, p, 1.5F));
    int forward = ((keys & W_) != 0) - ((keys & S_) != 0), strafe = ((keys & A_) != 0) - ((keys & D_) != 0);

    int wasForward = p->pfwd;
#ifndef V263
    if (!under && p->slowf) wasForward = 0;
#endif
    sprintC(p, keys, forward, wasSneak, wasForward, crouching, under);
    p->psneak = (keys & SNEAK_) != 0;
    p->sneak = p->psneak;
    p->pfwd = forward > 0;
#ifndef V263
    p->slowf = crouching && forward > 0;
#endif
    int in = ((crouching ? 9 : 0) + (forward + 1) * 3 + strafe + 1) * 2;
    p->ms = INPUT_[in]; p->mf = INPUT_[in + 1];
    if (p->water && p->sneak) p->my += (real) -0.04F;
    if (p->jump > 0) p->jump--;
#ifdef V263
    if (p->mx * p->mx + p->mz * p->mz < 9.0E-6) { p->mx = 0.0; p->mz = 0.0; }
#else
    if (ABSLT(p->mx, 0.003)) p->mx = 0.0;
    if (ABSLT(p->mz, 0.003)) p->mz = 0.0;
#endif
    if (ABSLT(p->my, 0.003)) p->my = 0.0;
    int jumping = (keys & JUMP_) != 0;
    if (jumping) {
        if (p->water && (!p->ground || p->depth > 0.4)) p->my += (real) 0.04F;
        else if (p->ground && p->jump == 0) { jumpC(w, p); p->jump = 10; }
    } else p->jump = 0;
    p->slides = 0;
    real fx = p->x, fy = p->ay, fz = p->z;
    if (p->water) swimC(w, p); else travelC(w, p, jumping, near);
    touchC(w, p, fx, fy, fz);
    if (p->eyes) p->medium |= M_EYES;
    int stand = (stands && !p->low) || fitsC(w, p, 1.8F);
    p->stand = stand;
    int low = p->low;
    if (stand) low = p->sneak;
    else if (fitsC(w, p, 1.5F)) low = 1;
    else if (fitsC(w, p, 0.6F)) REFUSE(p);
    if (low != p->low) { p->low = low; placeC(p, p->x, p->ay, p->z); }
    p->jmf = p->sprint;
    if ((nearPlayer(w, p) & K_LAVA) && touchesLava(w, p)) REFUSE(p);
}
#else
FN void moveEntity(const World* w, P* p, int* soul) {
    double x = p->mx, y = p->my, z = p->mz;
    if (p->web) {
        p->web = 0;
        x *= 0.25; y *= 0.05000000074505806; z *= 0.25;
        p->mx = 0.0; p->my = 0.0; p->mz = 0.0;
    }
    const double step = (double) 0.6F;
    int edged = p->ground && p->sneak;
    if (edged && !firm(p, x, z)) {
        double2 s = stayOn(wholeWorld(w), x, z, p->ax, p->ay, p->az, p->bx, p->by, p->bz);
        x = s.x; z = s.y;
    }
    int upX = POS(x), upZ = POS(z), downY = NEG(y), tall = TALL(p);
    uint tallAt = TALL_AT(p);
    long v = finer(p->ax + x);
    int lx = (int) (v >> 20), hx = otherEnd(v, SIDE, SIDE_AT, p->bx, x);
    v = finer(p->az + z);
    int lz = (int) (v >> 20), hz = otherEnd(v, SIDE, SIDE_AT, p->bz, z);
    v = finer(p->ay + y);
    int ly = (int) (v >> 20), hy = otherEnd(v, tall, tallAt, p->by, y);
    int wlx = min(lx, p->lx), whx = max(hx, p->hx), wlz = min(lz, p->lz), whz = max(hz, p->hz);
    Cell c;
    c.x = wlx >> 6; c.y = min(ly, p->ly) >> 6; c.z = wlz >> 6;
    ulong2 n = p->near;
    if (c.x != p->lx >> 6 || c.y != p->ly >> 6 || c.z != p->lz >> 6) n = nearAt(w, c.x, c.y, c.z);
    int cx1 = ((whx - 1) >> 6) - c.x, cz1 = ((whz - 1) >> 6) - c.z, cy1 = ((max(hy, p->hy) - 1) >> 6) - c.y;
    int far = p->odd || cx1 > 2 || cz1 > 2 || cy1 > 4 || OUT_OF_CELL(w, n);
    int stop = 0;
    double ex = x, ey = y, ez = z, lift = 0.0;
    uint all = far ? 0u : columns((2u << cx1) - 1u, (2u << cz1) - 1u);
    if (n.x & ((ulong) all * LAYERS54) & (far ? 0UL : CELLS54 >> (36 - 9 * cy1))) {
        Way q;
        q.n = n; q.c = c; q.all = all; q.upX = upX; q.upZ = upZ; q.tall = around(n) & NTALL ? 1 : 0;
        q.x = x; q.z = z; q.ax = p->ax; q.az = p->az; q.bx = p->bx; q.bz = p->bz;
        q.lx = p->lx; q.hx = p->hx; q.lz = p->lz; q.hz = p->hz; q.nlx = lx; q.nhx = hx; q.nlz = lz; q.nhz = hz;
        int from = downY ? p->ly : p->hy, to = downY ? ly : hy;
        if (from != to) {
            int f = levelAhead(w, &q, footprint(c, p->lx, p->hx, p->lz, p->hz), p->lx, p->hx, p->lz, p->hz, downY, from, to);
            if (f != NONE && halt(f, !downY, downY ? p->ay : p->by, &ey, tall, &ly, &hy)) stop = STOP_Y;
        }
        Walls r = walls(w, &q, ly, hy, p->ly + 39, p->hy);
        ex = r.x; ez = r.z; lx = r.lx; hx = r.hx; lz = r.lz; hz = r.hz;
        stop |= r.stop;
        if (r.stop && (r.held & r.stop) != r.stop && (p->ground || ((stop & STOP_Y) && downY))) {
            Step d;
            d.world = wholeWorld(w); d.way = q; d.tall = tall; d.tallAt = tallAt; d.ly = p->ly; d.hy = p->hy;
            d.ay = p->ay; d.by = p->by; d.y = y; d.x = ex; d.z = ez;
            int got = stepUp(&d);
            if (got < 0) far = 1;
            if (got > 0) {
                ex = d.x; ez = d.z; ey = d.y; lift = d.lift; stop = d.stop;
                lx = d.lx; hx = d.hx; ly = d.ly; hy = d.hy; lz = d.lz; hz = d.hz;
            }
        }
    }
    double ax, ay = p->ay, az, bx, by = p->by, bz;
    if (far) {
        Moved m = moveWide(wholeWorld(w), p->ground, p->ax, p->ay, p->az, p->bx, p->by, p->bz, x, y, z);
        ax = m.ax; ay = m.ay; az = m.az; bx = m.bx; by = m.by; bz = m.bz; stop = m.stop;
        lx = m.lx; ly = m.ly; lz = m.lz; hx = m.hx; hy = m.hy; hz = m.hz;
    } else {
        ay += lift; by += lift;
        ax = p->ax + ex; ay += ey; az = p->az + ez;
        bx = p->bx + ex; by += ey; bz = p->bz + ez;
    }
    p->ax = ax; p->ay = ay; p->az = az; p->bx = bx; p->by = by; p->bz = bz;
    p->lx = lx; p->ly = ly; p->lz = lz; p->hx = hx; p->hy = hy; p->hz = hz;
    place(p);
    p->colh = (stop & (STOP_X | STOP_Z)) != 0;
    p->colv = (stop & STOP_Y) != 0;
    p->ground = p->colv && downY;
    if (c.x != lx >> 6 || c.y != ly >> 6 || c.z != lz >> 6) n = nearAt(w, lx >> 6, ly >> 6, lz >> 6);
    p->near = n;
    uint near = around(n);
    int slime = 0;
    if (p->colv && (near & NSLIME)) {
        slime = flagsAt(w, middle(lx, hx, p->x), ifloor(ay - 0.20000000298023224), middle(lz, hz, p->z)) & K_SPRING;
    }
    if ((near & NWATER) && !p->water) waterMove(w, p);
    if (stop & STOP_X) p->mx = 0.0;
    if (stop & STOP_Z) p->mz = 0.0;
    if (stop & STOP_Y) {
        if (slime && !p->sneak) {
#ifdef LATER
            if (NEG(p->my) && !(slime & K_SLIME)) p->my *= 0.6600000262260437;
#endif
            if (NEG(p->my)) p->my = -p->my;
        } else {
            p->my = 0.0;
        }
    }
    if ((slime & K_SLIME) && !edged && p->ground && !p->sneak && ABSLT(p->my, 0.1)) {
        double d = 0.4 + fabs(p->my) * 0.2;
        p->mx *= d;
        p->mz *= d;
    }
    *soul = 0;
    if (near & (NWEB | NSOUL)) {
        int t = touched(wholeWorld(w), ax, ay, az, bx, by, bz);
        if (t & 1) p->web = 1;
        *soul = t > 1;
        for (t >>= 1; t > 0; t--) { p->mx *= 0.4; p->mz *= 0.4; }
    }
}

FN void moveFlying(const World* w, P* p, int strafe, int forward, float scale, float push) {
    if (strafe == 0 && forward == 0) return;
#ifdef LATER
    float rad = p->yaw * 0.017453292F;
#else
    float rad = over180(p->yaw * 3.14159265358979323846F);
#endif
    float a = scale * push;
    float s = a * sinRad(w, rad), c = a * cosRad(w, rad);
    float vx = (strafe == 0 ? 0.0F : strafe > 0 ? c : -c) - (forward == 0 ? 0.0F : forward > 0 ? s : -s);
    float vz = (forward == 0 ? 0.0F : forward > 0 ? c : -c) + (strafe == 0 ? 0.0F : strafe > 0 ? s : -s);
    p->mx += widen(vx);
    p->mz += widen(vz);
}

FN void tick(const World* w, P* p, int keys) {
    if (!p->seen) {
        p->near = nearAt(w, p->lx >> 6, p->ly >> 6, p->lz >> 6);
        p->seen = 1;
    }
    uint near = around(p->near);
    if (!(near & NWATER)) p->water = 0;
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
    int forward = (keys & W_) - (keys >> 1 & 1);
    int strafe = (keys >> 2 & 1) - (keys >> 3 & 1);
    int fwd = forward > 0 && !sneak;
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
    int lava = 0;
    if (near & NLAVA) lava = inLava(rareWorld(w), p->ax, p->ay, p->az, p->bx, p->by, p->bz);
    if (keys & JUMP_) {
        if (p->water || lava) {
            p->my += 0.03999999910593033;
        } else if (p->ground && p->jump == 0) {
            p->my = (double) 0.42F;
            int boost = p->amp >> 16 & 255;
            if (boost > 0) p->my += (double) ((float) boost * 0.1F);
            if (sprinting) {
                float f = p->yaw * 0.017453292F;
                p->mx += widen(-(sinRad(w, f) * 0.2F));
                p->mz += widen(cosRad(w, f) * 0.2F);
            }
            p->jump = 10;
        }
    } else {
        p->jump = 0;
    }
    float scale = sneak ? 0.29400003F : 0.98F;
    int diagonal = strafe != 0 && forward != 0 && !sneak;
    int ladder = (near & NCLIMB) && onLadder(w, p);
    int medium = (p->web ? 1 : 0) | (p->water ? 2 : 0) | (lava ? 4 : 0) | (ladder ? 8 : 0);
    int soul = 0;
    int wet = p->water;
    float push = 0.02F, f4 = 0.91F;
    if (!wet && !lava) {
        push = p->jmf ? 0.0259999987F : 0.02F;
        if (p->ground) {
            f4 = 0.546000063F;
            float grip = 0.999999821F;
            if (near & NSLIP) {
                f4 = w->kslip[cellAt(w, middle(p->lx, p->hx, p->x), (p->ly >> 6) - 1, middle(p->lz, p->hz, p->z))] * 0.91F;
                float cube = f4 * f4;
                cube = cube * f4;
                grip = fdivide(0.16277136F, cube);
            }
            int sp = min(p->amp & 255, 15), sl = min(p->amp >> 8 & 255, 15);
            push = w->speed[(sprinting * 16 + sp) * 16 + sl] * grip;
        }
    }
    moveFlying(w, p, strafe, forward, scale, diagonal ? overDiagonal(push) : push);
    double y0 = p->ay;
    if (ladder && !wet && !lava) {
        const double c = (double) 0.15F;
        p->mx = LT(p->mx, -c) ? -c : (LT(c, p->mx) ? c : p->mx);
        p->mz = LT(p->mz, -c) ? -c : (LT(c, p->mz) ? c : p->mz);
        if (LT(p->my, -0.15)) p->my = -0.15;
        if (p->sneak && NEG(p->my)) p->my = 0.0;
    }
    moveEntity(w, p, &soul);
    if (!wet && !lava) {
        if (p->colh && (around(p->near) & NCLIMB) && onLadder(w, p)) p->my = 0.2;
        p->my -= 0.08;
        p->my *= 0.9800000190734863;
        double drag = widen(f4);
        p->mx *= drag;
        p->mz *= drag;
    } else {
        double drag = wet ? (double) 0.8F : 0.5;
        p->mx *= drag;
        p->my *= wet ? 0.800000011920929 : 0.5;
        p->mz *= drag;
        p->my -= 0.02;
        if (p->colh) {
            double up = p->my + 0.6000000238418579 - p->ay + y0;
            if (offsetFree(wholeWorld(w), p->ax + p->mx, p->ay + up, p->az + p->mz, p->bx + p->mx, p->by + up, p->bz + p->mz)) p->my = 0.30000001192092896;
        }
    }
    p->medium = medium | (soul ? 16 : 0);
    p->jmf = p->sprint;
#ifdef LATER
    if (p->low != p->sneak) {
        double bx = p->ax + (double) 0.6F, by = p->ay + (p->sneak ? (double) 1.65F : (double) 1.8F), bz = p->az + (double) 0.6F;
        if (!boxed(wholeWorld(w), p->ax, p->ay, p->az, bx, by, bz)) {
            p->bx = bx; p->by = by; p->bz = bz; p->low = p->sneak;
            p->hx = high64(bx); p->hy = high64(by); p->hz = high64(bz);
            p->odd = 0;
        }
    }
#endif
}

#endif

FN void unpackBits(P* p, int b) {
    p->ground = (b & F_GROUND) != 0; p->colh = (b & F_COLH) != 0; p->water = (b & F_WATER) != 0; p->web = (b & F_WEB) != 0;
    p->sprint = (b & F_SPRINT) != 0; p->sneak = (b & F_SNEAK) != 0; p->psneak = (b & F_PSNEAK) != 0; p->pfwd = (b & F_PFWD) != 0;
    p->toggle = b >> SH_TOGGLE & 15; p->left = b >> SH_LEFT & 1023; p->jump = b >> SH_JUMP & 15;
    p->jmf = (b & F_JMF) != 0; p->colv = (b & F_COLV) != 0; p->over = 0; p->medium = 0; p->low = (b & F_LOW) != 0;
#ifdef CROUCH
    p->slowf = (b & F_SLOWF) != 0; p->stand = -1; p->known = 0; p->fall = 0.0F; p->eyes = 0; p->slides = 0; p->crossed = 0; p->depth = 0.0; p->left = 0;
#endif
}

FN int packBits(const P* p) {
    return (p->ground ? F_GROUND : 0) | (p->colh ? F_COLH : 0) | (p->water ? F_WATER : 0) | (p->web ? F_WEB : 0)
            | (p->sprint ? F_SPRINT : 0) | (p->sneak ? F_SNEAK : 0) | (p->psneak ? F_PSNEAK : 0) | (p->pfwd ? F_PFWD : 0)
            | p->toggle << SH_TOGGLE | p->left << SH_LEFT | p->jump << SH_JUMP
            | (p->jmf ? F_JMF : 0) | (p->colv ? F_COLV : 0) | (p->over ? F_OVER : 0) | (p->low ? F_LOW : 0)
#ifdef CROUCH
            | (p->slowf ? F_SLOWF : 0)
#endif
            ;
}

FN int unusual(double a, double b, double size) { return !ABSLT(b - a - size, 9.313225746154785e-10); }
FN void settle(P* p) {
    p->odd = unusual(p->ax, p->bx, (double) 0.6F) || unusual(p->az, p->bz, (double) 0.6F) || unusual(p->ay, p->by, HEIGHT(p));
    p->lx = low64(p->ax); p->ly = low64(p->ay); p->lz = low64(p->az);
    p->hx = high64(p->bx); p->hy = high64(p->by); p->hz = high64(p->bz);
    p->seen = 0;
    p->near = (ulong2) (0UL, 0UL);
}

FN void loadState(P* p, GLOBAL const double* d, GLOBAL const float* yaw, GLOBAL const int* bits, GLOBAL const int* amp, long n, long i) {
    p->x = d[i]; p->z = d[n + i];
    p->ax = d[2 * n + i]; p->ay = d[3 * n + i]; p->az = d[4 * n + i];
    p->bx = d[5 * n + i]; p->by = d[6 * n + i]; p->bz = d[7 * n + i];
    p->mx = d[8 * n + i]; p->my = d[9 * n + i]; p->mz = d[10 * n + i];
    p->yaw = yaw[i];
    p->amp = amp[i];
    unpackBits(p, bits[i]);
#ifdef CROUCH
    ulong rest = as_ulong(d[11 * n + i]);
    int medium = (int) (rest >> 32);
    p->medium = medium & ~(M_STAND | M_STANDS);
    p->stand = (medium & M_STAND) ? (medium & M_STANDS) != 0 : -1;
    p->fall = as_float((uint) rest);
#endif
    settle(p);
}

FN void storeState(const P* p, GLOBAL double* d, GLOBAL int* bits, long n, long i) {
    d[i] = p->x; d[n + i] = p->z;
    d[2 * n + i] = p->ax; d[3 * n + i] = p->ay; d[4 * n + i] = p->az;
    d[5 * n + i] = p->bx; d[6 * n + i] = p->by; d[7 * n + i] = p->bz;
    d[8 * n + i] = p->mx; d[9 * n + i] = p->my; d[10 * n + i] = p->mz;
    bits[i] = packBits(p);
#ifdef CROUCH
    d[11 * n + i] = as_double((ulong) (uint) (p->medium | (p->stand < 0 ? 0 : M_STAND | (p->stand ? M_STANDS : 0))) << 32 | as_uint(p->fall));
#endif
}

#define WORLD_ARGS __global const int* dims, __global const ushort* cells, __global const ulong2* nears, __global const int* kflags, \
    __global const int* kmeta, __global const float* kslip, __global const ulong* kinds, __global const double* boxes, \
    __global const float* sine, __global const float* speed
#ifdef LATER
#define WIDE_INIT w.wide = dims[6];
#else
#define WIDE_INIT
#endif
#define WORLD_INIT World w; WIDE_INIT w.x0 = dims[0]; w.y0 = dims[1]; w.z0 = dims[2]; w.sx = dims[3]; w.sy = dims[4]; w.sz = dims[5]; \
    w.cells = cells; w.near = nears; w.kflags = kflags; w.kmeta = kmeta; w.kslip = kslip; w.kinds = kinds; \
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

#ifdef CHECK_FOLLOW
__kernel void follow_one(__global const float* facing, __global const float* target, __global float* out) {
    size_t i = get_global_id(0);
    out[i] = followYaw(facing[i], target[i]);
}
#endif
