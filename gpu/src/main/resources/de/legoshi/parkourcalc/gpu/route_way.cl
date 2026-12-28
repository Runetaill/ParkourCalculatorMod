/* shared by all kernels that play ways: world of a window, ways, random numbers, finds. Order: tick.cl, follow.cl, way.cl, your file */
#pragma OPENCL EXTENSION cl_khr_global_int32_base_atomics : enable

#define FILE_ARGS __global const double* goals, __global const int* routes, __global const int* windows, __global const int* kflags, __global const int* kmeta, \
    __global const float* kslip, __global const int* kbox, __global const double* boxes, __global const ushort* cells, __global const ushort* nears, \
    __global const float* sine, __global const float* speed, __global const double* st, __global const float* stYaw, __global const int* stBits, __global const int* stAmp, \
    __global const int* oldKeys, __global const float* oldYaws, int states
#define FILE_WORLD(w, route) World w; { __global const int* r_ = routes + 16 * (route); w.x0 = r_[0]; w.y0 = r_[1]; w.z0 = r_[2]; w.sx = r_[3]; w.sy = r_[4]; w.sz = r_[5]; \
    w.cells = cells + r_[6]; w.near = nears + r_[6]; } w.kflags = kflags; w.kmeta = kmeta; w.kslip = kslip; w.kbox = kbox; w.boxes = boxes; w.sine = sine; w.speed = speed;
/* state s of the known ways into p */
#define FILE_STATE(p, s) loadState(p, st, stYaw, stBits, stAmp, states, s)

/* random numbers: ulong seed = (item, launch) mixed once, then next() */
FN ulong rndSeed(ulong a, ulong b) { ulong h = (a + 0x9E3779B97F4A7C15UL) * 0xBF58476D1CE4E5B9UL ^ (b + 0x94D049BB133111EBUL) * 0x9E3779B97F4A7C15UL; h ^= h >> 30; h *= 0xBF58476D1CE4E5B9UL; h ^= h >> 27; h *= 0x94D049BB133111EBUL; return h ^ h >> 31; }
FN uint rnd(ulong* s) { *s += 0x9E3779B97F4A7C15UL; ulong z = *s; z = (z ^ z >> 30) * 0xBF58476D1CE4E5B9UL; z = (z ^ z >> 27) * 0x94D049BB133111EBUL; return (uint) (z >> 32); }
FN int rndInt(ulong* s, int n) { return (int) mul_hi(rnd(s), (uint) n); }
FN float rndFloat(ulong* s) { return (float) (rnd(s) >> 8) * 5.9604645e-8f; }

/* finds: findAt[0] = how many were wanted; record = 4 + 2 * WAY ints: window, ticks, score (float bits), item, keys..., yaws... */
#ifndef WAY
#define WAY 60
#endif
#define FIND_INTS (4 + 2 * WAY)
#define FIND_ARGS __global volatile int* findAt, __global int* finds, int mostFinds

/* check of the frame: plays every known way of a window from its start and compares place and motion with the stored end */
__kernel void known_way(FILE_ARGS, __global int* out) {
    int i = (int) get_global_id(0);
    __global const int* win = windows + 8 * i;
    int first = routes[16 * win[0] + 7];
    FILE_WORLD(w, win[0])
    P p;
    FILE_STATE(&p, first + win[1]);
    for (int t = win[1]; t < win[2]; t++) { p.yaw = followYaw(p.yaw, oldYaws[first + t]); tick(&w, &p, oldKeys[first + t]); }
    int s = first + win[2];
    __global const double* g = goals + 8 * i;
    int bad = p.x != st[s] || p.z != st[states + s] || p.ay != st[3L * states + s] || p.mx != st[8L * states + s] || p.my != st[9L * states + s] || p.mz != st[10L * states + s];
    int in = p.ground && p.x >= g[0] && p.x <= g[1] && p.z >= g[2] && p.z <= g[3] && p.ay >= g[4] && p.ay <= g[5];
    out[i] = bad | (in ? 0 : 2);
}
