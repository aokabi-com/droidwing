#ifndef DROIDWING_STRBUF_H
#define DROIDWING_STRBUF_H

#include <stdlib.h>
#include <string.h>

/* Growable byte buffer. Allocation failures leave the buffer unchanged. */
typedef struct {
    char*  data;
    size_t len;
    size_t cap;
} StrBuf;

static inline void sb_init(StrBuf* sb)
{
    sb->data = NULL;
    sb->len = 0;
    sb->cap = 0;
}

static inline void sb_free(StrBuf* sb)
{
    free(sb->data);
    sb_init(sb);
}

static inline void sb_reset(StrBuf* sb)
{
    sb->len = 0;
}

static inline int sb_append(StrBuf* sb, const char* s, size_t n)
{
    if (sb->len + n > sb->cap) {
        size_t cap = sb->cap ? sb->cap : 256;
        while (cap < sb->len + n) {
            cap *= 2;
        }
        char* data = realloc(sb->data, cap);
        if (data == NULL) {
            return -1;
        }
        sb->data = data;
        sb->cap = cap;
    }
    if (n > 0) {
        memcpy(sb->data + sb->len, s, n);
        sb->len += n;
    }
    return 0;
}

static inline int sb_append_str(StrBuf* sb, const char* s)
{
    return sb_append(sb, s, strlen(s));
}

#endif /* DROIDWING_STRBUF_H */
