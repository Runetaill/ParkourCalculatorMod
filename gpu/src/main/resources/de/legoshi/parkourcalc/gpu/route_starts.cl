__kernel void starts_from(__global const int* ways, __global int* rest, int items) {
    __global const int* way = ways + (long) FIND_INTS * get_global_id(0);
    __global int* own = rest + way[3];
    long m = items;
    int size = way[1];
    own[0] = size;
    own[m] = 7;
    for (int t = 0; t < size; t++) own[(8 + t) * m] = way[4 + WAY + t];
    for (int t = 0; t < size; t += 4) {
        uint four = 0;
        for (int j = 0; j < 4 && t + j < size; j++) four |= (uint) way[4 + t + j] << 8 * j;
        own[(8 + WAY + (t >> 2)) * m] = (int) four;
    }
}
