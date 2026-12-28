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
    int seen;
    ulong2 near;
} P;

FN WorldR rareWorld(const World* w) {
    WorldR r;
    r.x0 = w->x0; r.y0 = w->y0; r.z0 = w->z0; r.sx = w->sx; r.sy = w->sy; r.sz = w->sz;
    r.cells = w->cells; r.kflags = w->kflags; r.kmeta = w->kmeta;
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

#ifdef NATIVE_F32
FN float fdivide(float a, float b) { return a / b; }
FN float froot(float a) { return sqrt(a); }
#else
FN float fdivide(float a, float b) { return (float) ((double) a / (double) b); }
FN float froot(float a) { return (float) sqrt((double) a); }
#endif

FN float overDiagonal(float a) {
    float q = a * 0.72153753F;
    return fma(fma(-q, 1.38592935F, a), 0.72153753F, q);
}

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

typedef struct { double ax, ay, az, bx, by, bz; int stop; } Moved;

#define STOP_X 1
#define STOP_Y 2
#define STOP_Z 4

FN uint footprint(Cell c, int lx, int hx, int lz, int hz) {
    return columns(span((lx >> 6) - c.x, ((hx - 1) >> 6) - c.x), span((lz >> 6) - c.z, ((hz - 1) >> 6) - c.z));
}

FN double slideAlong(const World* w, ulong2 n, Cell c, int alongZ, double a, double b, int bl, int bh, int ly, int hy, double d) {
    if (!NONZERO(d)) return d;
    int up = POS(d);
    double lead = up ? b : a;
    int from = up ? high64(lead) : low64(lead);
    double end = lead + d;
    int to = up ? high64(end) : low64(end);
    int f = wallAhead(w, n, c, alongZ, up, bl, bh, ly, hy, from, to);
    if (f == NONE) return d;
    double e = edge(f) - lead;
    return (up ? LT(e, d) : LT(d, e)) ? e : d;
}

RARE Moved stepUp(World world, ulong2 n, Cell c, double ax, double ay, double az, double bx, double by, double bz, double x, double z, double wx, double wy, double wz) {
    const World* w = &world;
    Moved r;
    const double step = (double) 0.6F;
    int lx = low64(ax), ly = low64(ay), lz = low64(az), hx = high64(bx), hy = high64(by), hz = high64(bz);
    int sx0 = NEG(x) ? low64(ax + x) : lx, sx1 = POS(x) ? high64(bx + x) : hx;
    int sz0 = NEG(z) ? low64(az + z) : lz, sz1 = POS(z) ? high64(bz + z) : hz;
    int top = high64(by + step);
    double up[2], gx[2], gz[2];
    for (int i = 0; i < 2; i++) {
        int f = i == 0 ? roofOver(w, n, c, footprint(c, sx0, sx1, sz0, sz1), sx0, sx1, sz0, sz1, hy, top)
                : roofOver(w, n, c, footprint(c, lx, hx, lz, hz), lx, hx, lz, hz, hy, top);
        double u = step;
        if (f != NONE) { double e = edge(f) - by; if (LT(e, u)) u = e; }
        up[i] = u;
        if (i == 1 && !NE(u, up[0])) { gx[1] = gx[0]; gz[1] = gz[0]; break; }
        int l = low64(ay + u), h = high64(by + u);
        gx[i] = slideAlong(w, n, c, 0, ax, bx, lz, hz, l, h, x);
        gz[i] = slideAlong(w, n, c, 1, az, bz, low64(ax + gx[i]), high64(bx + gx[i]), l, h, z);
    }
    int k = gx[0] * gx[0] + gz[0] * gz[0] > gx[1] * gx[1] + gz[1] * gz[1] ? 0 : 1;
    if (wx * wx + wz * wz >= gx[k] * gx[k] + gz[k] * gz[k]) {
        r.ax = ax; r.ay = ay; r.az = az; r.bx = bx; r.by = by; r.bz = bz; r.stop = -1;
        return r;
    }
    r.ax = ax + gx[k]; r.bx = bx + gx[k]; r.az = az + gz[k]; r.bz = bz + gz[k];
    double uy = ay + up[k], vy = by + up[k], y = -up[k];
    int nlx = low64(r.ax), nhx = high64(r.bx), nlz = low64(r.az), nhz = high64(r.bz);
    int f = floorUnder(w, n, c, footprint(c, nlx, nhx, nlz, nhz), nlx, nhx, nlz, nhz, low64(uy), ly);
    if (f != NONE) { double e = edge(f) - uy; if (LT(y, e)) y = e; }
    r.ay = uy + y; r.by = vy + y;
    r.stop = (NE(x, gx[k]) ? STOP_X : 0) | (NE(z, gz[k]) ? STOP_Z : 0) | (NE(wy, y) ? STOP_Y : 0);
    return r;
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
    r.stop = (NE(x, wx) ? STOP_X : 0) | (NE(y, wy) ? STOP_Y : 0) | (NE(z, wz) ? STOP_Z : 0);
    return r;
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

FN void moveEntity(const World* w, P* p, int* soul) {
    double x = p->mx, y = p->my, z = p->mz;
    if (p->web) {
        p->web = 0;
        x *= 0.25; y *= 0.05000000074505806; z *= 0.25;
        p->mx = 0.0; p->my = 0.0; p->mz = 0.0;
    }
    int edged = p->ground && p->sneak;
    if (edged) {
        double2 s = stayOn(*w, x, z, p->ax, p->ay, p->az, p->bx, p->by, p->bz);
        x = s.x; z = s.y;
    }
    int goX = NONZERO(x), goZ = NONZERO(z), upX = POS(x), upY = POS(y), upZ = POS(z), downY = NEG(y);
    double ax = p->ax + x, bx = p->bx + x, ay = p->ay + y, by = p->by + y, az = p->az + z, bz = p->bz + z;
    int lx = low64(ax), hx = high64(bx), ly = low64(ay), hy = high64(by), lz = low64(az), hz = high64(bz);
    Cell c;
    c.x = min(lx, p->lx) >> 6; c.y = min(ly, p->ly) >> 6; c.z = min(lz, p->lz) >> 6;
    int same = c.x == p->lx >> 6 && c.y == p->ly >> 6 && c.z == p->lz >> 6;
    ulong2 n = p->near;
    if (!same) n = nearAt(w, c.x, c.y, c.z);
    int wide = (max(hx, p->hx) >> 6) - c.x > 2 || (max(hz, p->hz) >> 6) - c.z > 2 || (max(hy, p->hy) >> 6) - c.y > 4 || OUT_OF_CELL(w, n);
    int stop = 0;
    if (wide || (n.x & CELLS54)) {
        int long_ = wide;
        if (!long_) {
            double wy = y;
            int f = NONE;
            uint cols = footprint(c, p->lx, p->hx, p->lz, p->hz);
            if (downY) f = floorUnder(w, n, c, cols, p->lx, p->hx, p->lz, p->hz, p->ly, ly);
            else if (upY) f = roofOver(w, n, c, cols, p->lx, p->hx, p->lz, p->hz, p->hy, hy);
            if (f != NONE) {
                double e = edge(f) - (downY ? p->ay : p->by);
                if (downY ? LT(y, e) : LT(e, y)) {
                    wy = e; stop = STOP_Y;
                    ay = p->ay + e; by = p->by + e;
                    ly = low64(ay); hy = high64(by);
                }
            }
            double fx = x, fz = z;
            if (goX) {
                f = wallAhead(w, n, c, 0, upX, p->lz, p->hz, ly, hy, upX ? p->hx : p->lx, upX ? hx : lx);
                if (f != NONE) {
                    double e = edge(f) - (upX ? p->bx : p->ax);
                    if (upX ? LT(e, x) : LT(x, e)) {
                        fx = e; stop |= STOP_X;
                        ax = p->ax + e; bx = p->bx + e;
                        lx = low64(ax); hx = high64(bx);
                    }
                }
            }
            if (goZ) {
                f = wallAhead(w, n, c, 1, upZ, lx, hx, ly, hy, upZ ? p->hz : p->lz, upZ ? hz : lz);
                if (f != NONE) {
                    double e = edge(f) - (upZ ? p->bz : p->az);
                    if (upZ ? LT(e, z) : LT(z, e)) {
                        fz = e; stop |= STOP_Z;
                        az = p->az + e; bz = p->bz + e;
                        lz = low64(az); hz = high64(bz);
                    }
                }
            }
            if ((stop & (STOP_X | STOP_Z)) && (p->ground || ((stop & STOP_Y) && downY))) {
                if (((p->hy + 39) >> 6) - c.y > 4) {
                    long_ = 1;
                } else {
                    Moved m = stepUp(*w, n, c, p->ax, p->ay, p->az, p->bx, p->by, p->bz, x, z, fx, y, fz);
                    if (m.stop >= 0) {
                        ax = m.ax; ay = m.ay; az = m.az; bx = m.bx; by = m.by; bz = m.bz; stop = m.stop;
                        lx = low64(ax); ly = low64(ay); lz = low64(az); hx = high64(bx); hy = high64(by); hz = high64(bz);
                    }
                }
            }
        }
        if (long_) {
            Moved m = moveWide(*w, p->ground, p->ax, p->ay, p->az, p->bx, p->by, p->bz, x, y, z);
            ax = m.ax; ay = m.ay; az = m.az; bx = m.bx; by = m.by; bz = m.bz; stop = m.stop;
            lx = low64(ax); ly = low64(ay); lz = low64(az); hx = high64(bx); hy = high64(by); hz = high64(bz);
        }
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
        int t = touched(*w, ax, ay, az, bx, by, bz);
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
            if (offsetFree(*w, p->ax + p->mx, p->ay + up, p->az + p->mz, p->bx + p->mx, p->by + up, p->bz + p->mz)) p->my = 0.30000001192092896;
        }
    }
    p->medium = medium | (soul ? 16 : 0);
    p->jmf = p->sprint;
#ifdef LATER
    if (p->low != p->sneak) {
        double bx = p->ax + (double) 0.6F, by = p->ay + (p->sneak ? (double) 1.65F : (double) 1.8F), bz = p->az + (double) 0.6F;
        if (!boxed(*w, p->ax, p->ay, p->az, bx, by, bz)) {
            p->bx = bx; p->by = by; p->bz = bz; p->low = p->sneak;
            p->hx = high64(bx); p->hy = high64(by); p->hz = high64(bz);
        }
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

FN void settle(P* p) {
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
    settle(p);
}

FN void storeState(const P* p, GLOBAL double* d, GLOBAL int* bits, long n, long i) {
    d[i] = p->x; d[n + i] = p->z;
    d[2 * n + i] = p->ax; d[3 * n + i] = p->ay; d[4 * n + i] = p->az;
    d[5 * n + i] = p->bx; d[6 * n + i] = p->by; d[7 * n + i] = p->bz;
    d[8 * n + i] = p->mx; d[9 * n + i] = p->my; d[10 * n + i] = p->mz;
    bits[i] = packBits(p);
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

#define real double
#define LE(a, b) (dkey(a) <= dkey(b))
FN double dabs(double v) { return as_double(DBITS(v) & 0x7fffffffffffffffL); }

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
