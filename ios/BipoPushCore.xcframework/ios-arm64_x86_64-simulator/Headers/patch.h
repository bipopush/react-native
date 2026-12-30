#ifndef BIPO_PATCH_H
#define BIPO_PATCH_H
#include <stddef.h>
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
enum { BIPO_PATCH_OK = 0, BIPO_PATCH_BAD_HEADER = 1, BIPO_PATCH_BAD_SIZE = 2, BIPO_PATCH_CORRUPT = 3 };
int64_t bipo_patch_size(const uint8_t *patch, size_t patch_size);
int bipo_patch(const uint8_t *old, size_t old_size, const uint8_t *patch, size_t patch_size, uint8_t *out, size_t out_size);
const char *bipo_patch_error(int code);
#ifdef __cplusplus
}
#endif
#endif
