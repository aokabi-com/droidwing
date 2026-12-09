/*
 * JNI bridge between libeb and com.aokabi.android.droidwing.eb.EbNative.
 *
 * - Native handles (EB_Book*, EB_Appendix*) are passed to Kotlin as jlong.
 * - All text is returned as UTF-8 byte arrays (never via NewStringUTF) so that
 *   any byte sequence coming out of a dictionary is safe.
 * - libeb is not thread safe; every entry point holds a single global mutex.
 */

#include <jni.h>
#include <pthread.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include <eb/eb.h>
#include <eb/appendix.h>
#include <eb/binary.h>
#include <eb/error.h>
#include <eb/font.h>
#include <eb/text.h>

#include "CharMap.h"
#include "log.h"
#include "strbuf.h"

#define READ_CHUNK      8192
#define MAX_TEXT_BYTES  (8 * 1024 * 1024)
#define MAX_BINARY_BYTES (64 * 1024 * 1024)

enum SearchMode { SEARCH_STARTS_WITH = 0, SEARCH_ENDS_WITH = 1, SEARCH_EXACT = 2 };

/* Flags for readArticleHtml(). Keep in sync with EbNative.kt. */
#define ARTICLE_FLAG_INLINE_IMAGES  0x1
#define ARTICLE_FLAG_SKIP_HEADING   0x2

/* Marker emitted in plain headings in place of an external character. */
#define GAIJI_MARKER '\x1b'

static pthread_mutex_t sLock = PTHREAD_MUTEX_INITIALIZER;
#define LOCK()   pthread_mutex_lock(&sLock)
#define UNLOCK() pthread_mutex_unlock(&sLock)

/* ------------------------------------------------------------------------ */
/* Per-call rendering context (passed to hooks as the "container").         */

typedef enum { MODE_PLAIN, MODE_HTML } RenderMode;

typedef struct {
    RenderMode mode;
    int        flags;

    /* When non-zero, character output goes to `capture` instead of libeb. */
    int        capturing;
    StrBuf     capture;

    /* State carried from a "begin" hook to its "end" hook. */
    int        mediaType;   /* 'b' bmp, 'j' jpeg */
    int        imagePage;
    int        imageOffset;
    int        monoWidth;
    int        monoHeight;
} RenderContext;

static void emit(EB_Book* book, RenderContext* ctx, const char* s, size_t n)
{
    if (ctx->capturing) {
        sb_append(&ctx->capture, s, n);
    } else {
        eb_write_text(book, s, n);
    }
}

static void emitStr(EB_Book* book, RenderContext* ctx, const char* s)
{
    emit(book, ctx, s, strlen(s));
}

static size_t ucs2ToUtf8(unsigned short c, char* out)
{
    if (c >= 0x800) {
        out[0] = (char) (0xe0 | (c >> 12));
        out[1] = (char) (0x80 | ((c >> 6) & 0x3f));
        out[2] = (char) (0x80 | (c & 0x3f));
        return 3;
    } else if (c >= 0x80) {
        out[0] = (char) (0xc0 | (c >> 6));
        out[1] = (char) (0x80 | (c & 0x3f));
        return 2;
    }
    out[0] = (char) c;
    return 1;
}

static void emitChar(EB_Book* book, RenderContext* ctx, unsigned short c)
{
    if (c == 0) {
        return;
    }
    if (ctx->mode == MODE_HTML) {
        switch (c) {
        case '<': emitStr(book, ctx, "&lt;");   return;
        case '>': emitStr(book, ctx, "&gt;");   return;
        case '&': emitStr(book, ctx, "&amp;");  return;
        case '"': emitStr(book, ctx, "&quot;"); return;
        }
    }
    char utf8[3];
    emit(book, ctx, utf8, ucs2ToUtf8(c, utf8));
}

static unsigned short jisToUcs2(unsigned int code)
{
    unsigned int x = ((code >> 8) & 0x7f) - 0x21;
    unsigned int y = (code & 0x7f) - 0x21;
    if (x >= 94 || y >= 94) {
        return '?';
    }
    return X208toUCS2Map[x][y];
}

/* Converts an EUC-JP string into UTF-8, appending to `out`. */
static void eucToUtf8(const char* euc, StrBuf* out)
{
    const unsigned char* p = (const unsigned char*) euc;
    while (*p) {
        if ((p[0] & 0x80) && p[1]) {
            char utf8[3];
            unsigned short c = jisToUcs2(((p[0] & 0x7f) << 8) | (p[1] & 0x7f));
            sb_append(out, utf8, ucs2ToUtf8(c, utf8));
            p += 2;
        } else {
            sb_append(out, (const char*) p, 1);
            p++;
        }
    }
}

/* ------------------------------------------------------------------------ */
/* Character hooks (shared by plain and HTML modes).                         */

#define HOOK(name) \
    static EB_Error_Code name(EB_Book* book, EB_Appendix* appendix, void* container, \
                              EB_Hook_Code code, int argc, const unsigned int* argv)
#define CTX ((RenderContext*) container)
#define UNUSED_HOOK_ARGS (void) appendix; (void) code; (void) argc; (void) argv

HOOK(hook_iso8859_1)
{
    UNUSED_HOOK_ARGS;
    emitChar(book, CTX, (unsigned short) (argv[0] & 0xff));
    return EB_SUCCESS;
}

HOOK(hook_narrowJisX0208)
{
    UNUSED_HOOK_ARGS;
    unsigned int c1 = (argv[0] >> 8) & 0xff;
    if (c1 == 0xa3) {
        emitChar(book, CTX, (unsigned short) (argv[0] & 0x7f));
    } else if (c1 == 0xa1) {
        unsigned int y = (argv[0] & 0x7f) - 0x21;
        emitChar(book, CTX, y < 94 ? X208A1ToUCS2Map[y] : '?');
    } else {
        emitChar(book, CTX, jisToUcs2(argv[0]));
    }
    return EB_SUCCESS;
}

HOOK(hook_wideJisX0208)
{
    UNUSED_HOOK_ARGS;
    emitChar(book, CTX, jisToUcs2(argv[0]));
    return EB_SUCCESS;
}

HOOK(hook_gb2312)
{
    UNUSED_HOOK_ARGS;
    unsigned int x = ((argv[0] >> 8) & 0x7f) - 0x21;
    unsigned int y = (argv[0] & 0x7f) - 0x21;
    emitChar(book, CTX, (x < 94 && y < 94) ? GB2312toUCS2Map[x][y] : '?');
    return EB_SUCCESS;
}

/* Writes the appendix alternation text for an external character, if any. */
static int emitAltText(EB_Book* book, EB_Appendix* appendix, RenderContext* ctx,
                       int wide, int fontCode)
{
    if (appendix == NULL) {
        return 0;
    }
    char alt[EB_MAX_ALTERNATION_TEXT_LENGTH + 1];
    EB_Error_Code err = wide
        ? eb_wide_alt_character_text(appendix, fontCode, alt)
        : eb_narrow_alt_character_text(appendix, fontCode, alt);
    if (err != EB_SUCCESS || alt[0] == '\0') {
        return 0;
    }
    StrBuf utf8;
    sb_init(&utf8);
    eucToUtf8(alt, &utf8);
    if (ctx->mode == MODE_HTML) {
        for (size_t i = 0; i < utf8.len; ++i) {
            unsigned char c = (unsigned char) utf8.data[i];
            if (c < 0x80) {
                emitChar(book, ctx, c);
            } else {
                emit(book, ctx, utf8.data + i, 1);
            }
        }
    } else {
        emit(book, ctx, utf8.data, utf8.len);
    }
    sb_free(&utf8);
    return 1;
}

static void emitGaiji(EB_Book* book, EB_Appendix* appendix, RenderContext* ctx,
                      int wide, int fontCode)
{
    if (emitAltText(book, appendix, ctx, wide, fontCode)) {
        return;
    }
    char str[64];
    int n;
    if (ctx->mode == MODE_HTML) {
        n = snprintf(str, sizeof(str), "<img class=\"gaiji %s\" src=\"font/%c/%04x\" alt=\"\">",
                     wide ? "wide" : "narrow", wide ? 'w' : 'n', fontCode);
    } else {
        n = snprintf(str, sizeof(str), "%c%c%04x", GAIJI_MARKER, wide ? 'W' : 'N', fontCode);
    }
    emit(book, ctx, str, (size_t) n);
}

HOOK(hook_narrowFont)
{
    (void) code; (void) argc;
    emitGaiji(book, appendix, CTX, 0, (int) argv[0]);
    return EB_SUCCESS;
}

HOOK(hook_wideFont)
{
    (void) code; (void) argc;
    emitGaiji(book, appendix, CTX, 1, (int) argv[0]);
    return EB_SUCCESS;
}

/* ------------------------------------------------------------------------ */
/* HTML-only hooks.                                                          */

#define TAG_HOOK(name, tag) \
    HOOK(name) { UNUSED_HOOK_ARGS; emitStr(book, CTX, tag); return EB_SUCCESS; }

TAG_HOOK(hook_newline,          "<br>")
TAG_HOOK(hook_beginSubscript,   "<sub>")
TAG_HOOK(hook_endSubscript,     "</sub>")
TAG_HOOK(hook_beginSuperscript, "<sup>")
TAG_HOOK(hook_endSuperscript,   "</sup>")
TAG_HOOK(hook_beginEmphasis,    "<em>")
TAG_HOOK(hook_endEmphasis,      "</em>")
TAG_HOOK(hook_beginDecoration,  "<b>")
TAG_HOOK(hook_endDecoration,    "</b>")
TAG_HOOK(hook_beginKeyword,     "<span class=\"keyword\">")
TAG_HOOK(hook_endKeyword,       "</span>")
TAG_HOOK(hook_endWave,          "</a>")
TAG_HOOK(hook_endMpeg,          "</a>")

HOOK(hook_setIndent)
{
    UNUSED_HOOK_ARGS;
    /* argv[1] is the indent level (1 = no indent); render it as leading space. */
    if (argv[1] > 1 && argv[1] < 32) {
        char str[96];
        int n = snprintf(str, sizeof(str),
                         "<span class=\"indent\" style=\"display:inline-block;width:%uem\"></span>",
                         argv[1] - 1);
        emit(book, CTX, str, (size_t) n);
    }
    return EB_SUCCESS;
}

static void beginCapture(RenderContext* ctx)
{
    ctx->capturing = 1;
    sb_reset(&ctx->capture);
}

/* Stops capturing and writes `<a href="...">captured</a>`. */
static void endCaptureAsLink(EB_Book* book, RenderContext* ctx, const char* href)
{
    ctx->capturing = 0;
    emitStr(book, ctx, "<a href=\"");
    emitStr(book, ctx, href);
    emitStr(book, ctx, "\">");
    if (ctx->capture.len > 0) {
        emit(book, ctx, ctx->capture.data, ctx->capture.len);
    } else {
        emitStr(book, ctx, "&#x2192;");
    }
    emitStr(book, ctx, "</a>");
    sb_reset(&ctx->capture);
}

HOOK(hook_beginReference)
{
    UNUSED_HOOK_ARGS; (void) book;
    beginCapture(CTX);
    return EB_SUCCESS;
}

HOOK(hook_endReference)
{
    UNUSED_HOOK_ARGS;
    char href[48];
    snprintf(href, sizeof(href), "ref/%u/%u", argv[1], argv[2]);
    if (CTX->capturing) {
        endCaptureAsLink(book, CTX, href);
    }
    return EB_SUCCESS;
}

static void beginColorGraphic(RenderContext* ctx, int type, unsigned int page, unsigned int offset)
{
    ctx->mediaType   = type;
    ctx->imagePage   = (int) page;
    ctx->imageOffset = (int) offset;
    if (!(ctx->flags & ARTICLE_FLAG_INLINE_IMAGES)) {
        beginCapture(ctx);
    }
}

static void endColorGraphic(EB_Book* book, RenderContext* ctx, int inlineImage)
{
    char href[64];
    snprintf(href, sizeof(href), "img/%s/%d/%d",
             ctx->mediaType == 'j' ? "jpeg" : "bmp", ctx->imagePage, ctx->imageOffset);
    if (inlineImage) {
        char str[128];
        int n = snprintf(str, sizeof(str),
                         "<a href=\"%s\"><img class=\"graphic\" src=\"%s\" alt=\"\"></a>", href, href);
        emit(book, ctx, str, (size_t) n);
    } else if (ctx->capturing) {
        endCaptureAsLink(book, ctx, href);
    }
}

HOOK(hook_beginColorBmp)  { UNUSED_HOOK_ARGS; (void) book; beginColorGraphic(CTX, 'b', argv[2], argv[3]); return EB_SUCCESS; }
HOOK(hook_beginColorJpeg) { UNUSED_HOOK_ARGS; (void) book; beginColorGraphic(CTX, 'j', argv[2], argv[3]); return EB_SUCCESS; }

HOOK(hook_endColorGraphic)
{
    UNUSED_HOOK_ARGS;
    endColorGraphic(book, CTX, (CTX->flags & ARTICLE_FLAG_INLINE_IMAGES) != 0);
    return EB_SUCCESS;
}

/* "In-line" color graphics are always meant to be shown in place. */
HOOK(hook_beginInColorBmp)
{
    UNUSED_HOOK_ARGS; (void) book;
    CTX->mediaType = 'b'; CTX->imagePage = (int) argv[2]; CTX->imageOffset = (int) argv[3];
    return EB_SUCCESS;
}

HOOK(hook_beginInColorJpeg)
{
    UNUSED_HOOK_ARGS; (void) book;
    CTX->mediaType = 'j'; CTX->imagePage = (int) argv[2]; CTX->imageOffset = (int) argv[3];
    return EB_SUCCESS;
}

HOOK(hook_endInColorGraphic)
{
    UNUSED_HOOK_ARGS;
    endColorGraphic(book, CTX, 1);
    return EB_SUCCESS;
}

HOOK(hook_beginMonoGraphic)
{
    UNUSED_HOOK_ARGS; (void) book;
    CTX->monoHeight = (int) argv[2];
    CTX->monoWidth  = (int) argv[3];
    return EB_SUCCESS;
}

HOOK(hook_endMonoGraphic)
{
    UNUSED_HOOK_ARGS;
    if (CTX->monoWidth <= 0 || CTX->monoHeight <= 0) {
        return EB_SUCCESS;
    }
    char str[160];
    int n = snprintf(str, sizeof(str), "<img class=\"mono\" src=\"img/mono/%u/%u/%d/%d\" alt=\"\">",
                     argv[1], argv[2], CTX->monoWidth, CTX->monoHeight);
    emit(book, CTX, str, (size_t) n);
    return EB_SUCCESS;
}

HOOK(hook_beginWave)
{
    UNUSED_HOOK_ARGS;
    char str[96];
    int n = snprintf(str, sizeof(str), "<a class=\"sound\" href=\"wave/%u/%u/%u/%u\">",
                     argv[2], argv[3], argv[4], argv[5]);
    emit(book, CTX, str, (size_t) n);
    return EB_SUCCESS;
}

HOOK(hook_beginMpeg)
{
    UNUSED_HOOK_ARGS;
    char str[96];
    int n = snprintf(str, sizeof(str), "<a class=\"movie\" href=\"mpeg/%u/%u/%u/%u\">",
                     argv[2], argv[3], argv[4], argv[5]);
    emit(book, CTX, str, (size_t) n);
    return EB_SUCCESS;
}

static const EB_Hook sPlainHooks[] = {
    { EB_HOOK_NARROW_FONT,          hook_narrowFont },
    { EB_HOOK_WIDE_FONT,            hook_wideFont },
    { EB_HOOK_ISO8859_1,            hook_iso8859_1 },
    { EB_HOOK_NARROW_JISX0208,      hook_narrowJisX0208 },
    { EB_HOOK_WIDE_JISX0208,        hook_wideJisX0208 },
    { EB_HOOK_GB2312,               hook_gb2312 },
    { EB_HOOK_NULL,                 NULL },
};

static const EB_Hook sHtmlHooks[] = {
    { EB_HOOK_NARROW_FONT,          hook_narrowFont },
    { EB_HOOK_WIDE_FONT,            hook_wideFont },
    { EB_HOOK_ISO8859_1,            hook_iso8859_1 },
    { EB_HOOK_NARROW_JISX0208,      hook_narrowJisX0208 },
    { EB_HOOK_WIDE_JISX0208,        hook_wideJisX0208 },
    { EB_HOOK_GB2312,               hook_gb2312 },
    { EB_HOOK_NEWLINE,              hook_newline },
    { EB_HOOK_SET_INDENT,           hook_setIndent },
    { EB_HOOK_BEGIN_SUBSCRIPT,      hook_beginSubscript },
    { EB_HOOK_END_SUBSCRIPT,        hook_endSubscript },
    { EB_HOOK_BEGIN_SUPERSCRIPT,    hook_beginSuperscript },
    { EB_HOOK_END_SUPERSCRIPT,      hook_endSuperscript },
    { EB_HOOK_BEGIN_EMPHASIS,       hook_beginEmphasis },
    { EB_HOOK_END_EMPHASIS,         hook_endEmphasis },
    { EB_HOOK_BEGIN_DECORATION,     hook_beginDecoration },
    { EB_HOOK_END_DECORATION,       hook_endDecoration },
    { EB_HOOK_BEGIN_KEYWORD,        hook_beginKeyword },
    { EB_HOOK_END_KEYWORD,          hook_endKeyword },
    { EB_HOOK_BEGIN_REFERENCE,      hook_beginReference },
    { EB_HOOK_END_REFERENCE,        hook_endReference },
    { EB_HOOK_BEGIN_COLOR_BMP,      hook_beginColorBmp },
    { EB_HOOK_BEGIN_COLOR_JPEG,     hook_beginColorJpeg },
    { EB_HOOK_END_COLOR_GRAPHIC,    hook_endColorGraphic },
    { EB_HOOK_BEGIN_IN_COLOR_BMP,   hook_beginInColorBmp },
    { EB_HOOK_BEGIN_IN_COLOR_JPEG,  hook_beginInColorJpeg },
    { EB_HOOK_END_IN_COLOR_GRAPHIC, hook_endInColorGraphic },
    { EB_HOOK_BEGIN_MONO_GRAPHIC,   hook_beginMonoGraphic },
    { EB_HOOK_END_MONO_GRAPHIC,     hook_endMonoGraphic },
    { EB_HOOK_BEGIN_WAVE,           hook_beginWave },
    { EB_HOOK_END_WAVE,             hook_endWave },
    { EB_HOOK_BEGIN_MPEG,           hook_beginMpeg },
    { EB_HOOK_END_MPEG,             hook_endMpeg },
    { EB_HOOK_NULL,                 NULL },
};

static EB_Hookset sPlainHookset;
static EB_Hookset sHtmlHookset;
static int        sInitialized;

/* ------------------------------------------------------------------------ */
/* Helpers.                                                                  */

static inline EB_Book*     toBook(jlong h)     { return (EB_Book*) (intptr_t) h; }
static inline EB_Appendix* toAppendix(jlong h) { return (EB_Appendix*) (intptr_t) h; }

static jbyteArray toByteArray(JNIEnv* env, const char* data, size_t len)
{
    jbyteArray array = (*env)->NewByteArray(env, (jsize) len);
    if (array != NULL && len > 0) {
        (*env)->SetByteArrayRegion(env, array, 0, (jsize) len, (const jbyte*) data);
    }
    return array;
}

/* Selects the subbook (and the matching appendix subbook). Caller holds LOCK. */
static int selectSubbook(EB_Book* book, EB_Appendix* appendix, int subbook)
{
    EB_Subbook_Code current;
    if (eb_subbook(book, &current) != EB_SUCCESS || current != subbook) {
        EB_Error_Code err = eb_set_subbook(book, subbook);
        if (err != EB_SUCCESS) {
            LOGE("eb_set_subbook(%d): %s", subbook, eb_error_message(err));
            return -1;
        }
        /* Prefer the 16 dot font; otherwise use the smallest one available. */
        if (eb_set_font(book, EB_FONT_16) != EB_SUCCESS) {
            EB_Font_Code fonts[EB_MAX_FONTS];
            int count = 0;
            if (eb_font_list(book, fonts, &count) == EB_SUCCESS && count > 0) {
                eb_set_font(book, fonts[0]);
            }
        }
    }

    if (appendix != NULL) {
        EB_Subbook_Code codes[EB_MAX_SUBBOOKS];
        int count = 0;
        if (eb_appendix_subbook_list(appendix, codes, &count) != EB_SUCCESS || count == 0) {
            return 0;
        }
        EB_Subbook_Code target = (count == 1) ? codes[0] : subbook;
        if (eb_appendix_subbook(appendix, &current) != EB_SUCCESS || current != target) {
            EB_Error_Code err = eb_set_appendix_subbook(appendix, target);
            if (err != EB_SUCCESS) {
                LOGW("eb_set_appendix_subbook(%d): %s", target, eb_error_message(err));
            }
        }
    }
    return 0;
}

typedef EB_Error_Code (*ReadFunc)(EB_Book*, EB_Appendix*, EB_Hookset*, void*,
                                  size_t, char*, ssize_t*);

/* Reads heading or text at `pos` until the stop code, appending to `out`. */
static int readUntilStop(EB_Book* book, EB_Appendix* appendix, EB_Hookset* hookset,
                         RenderContext* ctx, ReadFunc read, int page, int offset, StrBuf* out)
{
    EB_Position pos = { .page = page, .offset = offset };
    EB_Error_Code err = eb_seek_text(book, &pos);
    if (err != EB_SUCCESS) {
        LOGE("eb_seek_text(%d, %d): %s", page, offset, eb_error_message(err));
        return -1;
    }

    char chunk[READ_CHUNK];
    for (;;) {
        ssize_t len = 0;
        err = read(book, appendix, hookset, ctx, sizeof(chunk), chunk, &len);
        if (err != EB_SUCCESS) {
            LOGE("eb_read_text: %s", eb_error_message(err));
            return -1;
        }
        sb_append(out, chunk, (size_t) len);
        if (eb_is_text_stopped(book) || len == 0 || out->len > MAX_TEXT_BYTES) {
            break;
        }
    }
    /* Close a reference/graphic label left open by a truncated entry. */
    if (ctx->capturing) {
        ctx->capturing = 0;
        sb_append(out, ctx->capture.data, ctx->capture.len);
        sb_reset(&ctx->capture);
    }
    return 0;
}

static jbyteArray readBinaryData(JNIEnv* env, EB_Book* book)
{
    StrBuf data;
    sb_init(&data);
    char chunk[READ_CHUNK];
    for (;;) {
        ssize_t len = 0;
        EB_Error_Code err = eb_read_binary(book, sizeof(chunk), chunk, &len);
        if (err != EB_SUCCESS) {
            LOGE("eb_read_binary: %s", eb_error_message(err));
            sb_free(&data);
            return NULL;
        }
        if (len <= 0) {
            break;
        }
        sb_append(&data, chunk, (size_t) len);
        if (data.len > MAX_BINARY_BYTES) {
            break;
        }
    }
    jbyteArray result = toByteArray(env, data.data, data.len);
    sb_free(&data);
    return result;
}

/* ------------------------------------------------------------------------ */
/* JNI entry points.                                                         */

#define JNI_FN(name) Java_com_aokabi_android_droidwing_eb_EbNative_##name

JNIEXPORT jboolean JNICALL JNI_FN(initialize)(JNIEnv* env, jclass clazz)
{
    (void) env; (void) clazz;
    LOCK();
    if (!sInitialized) {
        if (eb_initialize_library() == EB_SUCCESS) {
            eb_initialize_hookset(&sPlainHookset);
            eb_set_hooks(&sPlainHookset, sPlainHooks);
            eb_initialize_hookset(&sHtmlHookset);
            eb_set_hooks(&sHtmlHookset, sHtmlHooks);
            sInitialized = 1;
        }
    }
    int ok = sInitialized;
    UNLOCK();
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL JNI_FN(openBook)(JNIEnv* env, jclass clazz, jstring jpath)
{
    (void) clazz;
    const char* path = (*env)->GetStringUTFChars(env, jpath, NULL);
    if (path == NULL) {
        return 0;
    }
    EB_Book* book = malloc(sizeof(EB_Book));
    if (book == NULL) {
        (*env)->ReleaseStringUTFChars(env, jpath, path);
        return 0;
    }

    LOCK();
    eb_initialize_book(book);
    EB_Error_Code err = eb_bind(book, path);
    if (err != EB_SUCCESS) {
        LOGE("eb_bind(%s): %s", path, eb_error_message(err));
        eb_finalize_book(book);
        free(book);
        book = NULL;
    }
    UNLOCK();

    (*env)->ReleaseStringUTFChars(env, jpath, path);
    return (jlong) (intptr_t) book;
}

JNIEXPORT void JNICALL JNI_FN(closeBook)(JNIEnv* env, jclass clazz, jlong handle)
{
    (void) env; (void) clazz;
    EB_Book* book = toBook(handle);
    if (book == NULL) {
        return;
    }
    LOCK();
    eb_finalize_book(book);
    UNLOCK();
    free(book);
}

JNIEXPORT jlong JNICALL JNI_FN(openAppendix)(JNIEnv* env, jclass clazz, jstring jpath)
{
    (void) clazz;
    const char* path = (*env)->GetStringUTFChars(env, jpath, NULL);
    if (path == NULL) {
        return 0;
    }
    EB_Appendix* appendix = malloc(sizeof(EB_Appendix));
    if (appendix == NULL) {
        (*env)->ReleaseStringUTFChars(env, jpath, path);
        return 0;
    }

    LOCK();
    eb_initialize_appendix(appendix);
    EB_Error_Code err = eb_bind_appendix(appendix, path);
    if (err != EB_SUCCESS) {
        LOGE("eb_bind_appendix(%s): %s", path, eb_error_message(err));
        eb_finalize_appendix(appendix);
        free(appendix);
        appendix = NULL;
    }
    UNLOCK();

    (*env)->ReleaseStringUTFChars(env, jpath, path);
    return (jlong) (intptr_t) appendix;
}

JNIEXPORT void JNICALL JNI_FN(closeAppendix)(JNIEnv* env, jclass clazz, jlong handle)
{
    (void) env; (void) clazz;
    EB_Appendix* appendix = toAppendix(handle);
    if (appendix == NULL) {
        return;
    }
    LOCK();
    eb_finalize_appendix(appendix);
    UNLOCK();
    free(appendix);
}

JNIEXPORT jint JNICALL JNI_FN(characterCode)(JNIEnv* env, jclass clazz, jlong handle)
{
    (void) env; (void) clazz;
    EB_Character_Code code = EB_CHARCODE_INVALID;
    LOCK();
    eb_character_code(toBook(handle), &code);
    UNLOCK();
    return (jint) code;
}

JNIEXPORT jintArray JNICALL JNI_FN(subbookList)(JNIEnv* env, jclass clazz, jlong handle)
{
    (void) clazz;
    EB_Subbook_Code codes[EB_MAX_SUBBOOKS];
    int count = 0;
    LOCK();
    EB_Error_Code err = eb_subbook_list(toBook(handle), codes, &count);
    UNLOCK();
    if (err != EB_SUCCESS) {
        count = 0;
    }
    jint values[EB_MAX_SUBBOOKS];
    for (int i = 0; i < count; ++i) {
        values[i] = (jint) codes[i];
    }
    jintArray result = (*env)->NewIntArray(env, count);
    if (result != NULL && count > 0) {
        (*env)->SetIntArrayRegion(env, result, 0, count, values);
    }
    return result;
}

/* Returns the raw (book character set) title bytes. */
JNIEXPORT jbyteArray JNICALL JNI_FN(subbookTitle)(JNIEnv* env, jclass clazz, jlong handle, jint subbook)
{
    (void) clazz;
    char title[EB_MAX_TITLE_LENGTH + 1];
    LOCK();
    EB_Error_Code err = eb_subbook_title2(toBook(handle), subbook, title);
    UNLOCK();
    if (err != EB_SUCCESS) {
        return NULL;
    }
    return toByteArray(env, title, strlen(title));
}

/* Bit mask of supported search modes: 1 << SearchMode. */
JNIEXPORT jint JNICALL JNI_FN(searchMethods)(JNIEnv* env, jclass clazz, jlong handle, jint subbook)
{
    (void) env; (void) clazz;
    EB_Book* book = toBook(handle);
    int mask = 0;
    LOCK();
    if (selectSubbook(book, NULL, subbook) == 0) {
        if (eb_have_word_search(book))      mask |= 1 << SEARCH_STARTS_WITH;
        if (eb_have_endword_search(book))   mask |= 1 << SEARCH_ENDS_WITH;
        if (eb_have_exactword_search(book)) mask |= 1 << SEARCH_EXACT;
    }
    UNLOCK();
    return mask;
}

/*
 * Searches `query` (NUL-terminated, in the book's character set).
 * Returns [headingPage, headingOffset, textPage, textOffset] * hits.
 */
JNIEXPORT jintArray JNICALL JNI_FN(search)(JNIEnv* env, jclass clazz, jlong handle, jint subbook,
                                           jbyteArray jquery, jint mode, jint maxHits)
{
    (void) clazz;
    EB_Book* book = toBook(handle);
    if (book == NULL || maxHits <= 0) {
        return (*env)->NewIntArray(env, 0);
    }

    jsize qlen = (*env)->GetArrayLength(env, jquery);
    char* query = calloc((size_t) qlen + 1, 1);
    EB_Hit* hits = calloc((size_t) maxHits, sizeof(EB_Hit));
    if (query == NULL || hits == NULL) {
        free(query);
        free(hits);
        return NULL;
    }
    (*env)->GetByteArrayRegion(env, jquery, 0, qlen, (jbyte*) query);

    int count = 0;
    LOCK();
    if (selectSubbook(book, NULL, subbook) == 0) {
        EB_Error_Code err;
        switch (mode) {
        case SEARCH_ENDS_WITH: err = eb_search_endword(book, query);   break;
        case SEARCH_EXACT:     err = eb_search_exactword(book, query); break;
        default:               err = eb_search_word(book, query);      break;
        }
        if (err == EB_SUCCESS) {
            /*
             * Indexes often list one entry under several keys (e.g. kana and
             * kanji), which shows up as consecutive hits with the same
             * heading. Drop those so each entry appears once.
             */
            EB_Hit batch[64];
            int lastPage = -1;
            int lastOffset = -1;
            while (count < maxHits) {
                int n = 0;
                err = eb_hit_list(book, (int) (sizeof(batch) / sizeof(batch[0])), batch, &n);
                if (err != EB_SUCCESS) {
                    LOGE("eb_hit_list: %s", eb_error_message(err));
                    count = 0;
                    break;
                }
                if (n == 0) {
                    break;
                }
                for (int i = 0; i < n && count < maxHits; ++i) {
                    if (batch[i].heading.page == lastPage && batch[i].heading.offset == lastOffset) {
                        continue;
                    }
                    lastPage = batch[i].heading.page;
                    lastOffset = batch[i].heading.offset;
                    hits[count++] = batch[i];
                }
            }
        } else if (err != EB_ERR_NO_SUCH_SEARCH) {
            LOGW("search: %s", eb_error_message(err));
        }
    }
    UNLOCK();

    jintArray result = (*env)->NewIntArray(env, count * 4);
    if (result != NULL && count > 0) {
        jint* values = malloc(sizeof(jint) * (size_t) count * 4);
        if (values != NULL) {
            for (int i = 0; i < count; ++i) {
                values[i * 4 + 0] = hits[i].heading.page;
                values[i * 4 + 1] = hits[i].heading.offset;
                values[i * 4 + 2] = hits[i].text.page;
                values[i * 4 + 3] = hits[i].text.offset;
            }
            (*env)->SetIntArrayRegion(env, result, 0, count * 4, values);
            free(values);
        }
    }
    free(query);
    free(hits);
    return result;
}

/*
 * Reads a heading as UTF-8 plain text. External characters without an
 * appendix alternation are encoded as ESC + 'N'/'W' + 4 hex digits.
 */
JNIEXPORT jbyteArray JNICALL JNI_FN(readHeading)(JNIEnv* env, jclass clazz, jlong handle, jint subbook,
                                                 jlong jappendix, jint page, jint offset)
{
    (void) clazz;
    EB_Book* book = toBook(handle);
    EB_Appendix* appendix = toAppendix(jappendix);

    RenderContext ctx;
    memset(&ctx, 0, sizeof(ctx));
    ctx.mode = MODE_PLAIN;
    sb_init(&ctx.capture);
    StrBuf out;
    sb_init(&out);

    jbyteArray result = NULL;
    LOCK();
    if (book != NULL && selectSubbook(book, appendix, subbook) == 0
            && readUntilStop(book, appendix, &sPlainHookset, &ctx, eb_read_heading,
                             page, offset, &out) == 0) {
        result = toByteArray(env, out.data, out.len);
    }
    UNLOCK();

    sb_free(&out);
    sb_free(&ctx.capture);
    return result;
}

/*
 * Reads an entry as an HTML fragment (UTF-8):
 *   <div class="heading">...</div><div class="text">...</div>
 * Resource URLs are relative (font/, img/, ref/, wave/, mpeg/).
 */
JNIEXPORT jbyteArray JNICALL JNI_FN(readArticleHtml)(JNIEnv* env, jclass clazz, jlong handle, jint subbook,
                                                     jlong jappendix, jint headingPage, jint headingOffset,
                                                     jint textPage, jint textOffset, jint flags)
{
    (void) clazz;
    EB_Book* book = toBook(handle);
    EB_Appendix* appendix = toAppendix(jappendix);

    RenderContext ctx;
    memset(&ctx, 0, sizeof(ctx));
    ctx.mode = MODE_HTML;
    ctx.flags = flags;
    sb_init(&ctx.capture);
    StrBuf out;
    sb_init(&out);

    int ok = 0;
    LOCK();
    if (book != NULL && selectSubbook(book, appendix, subbook) == 0) {
        ok = 1;
        if (!(flags & ARTICLE_FLAG_SKIP_HEADING)) {
            sb_append_str(&out, "<div class=\"heading\">");
            ok = readUntilStop(book, appendix, &sHtmlHookset, &ctx, eb_read_heading,
                               headingPage, headingOffset, &out) == 0;
            sb_append_str(&out, "</div>");
        }
        if (ok) {
            sb_append_str(&out, "<div class=\"text\">");
            ok = readUntilStop(book, appendix, &sHtmlHookset, &ctx, eb_read_text,
                               textPage, textOffset, &out) == 0;
            sb_append_str(&out, "</div>");
        }
    }
    UNLOCK();

    jbyteArray result = ok ? toByteArray(env, out.data, out.len) : NULL;
    sb_free(&out);
    sb_free(&ctx.capture);
    return result;
}

/*
 * Returns the bitmap of an external character in the current font size:
 * [width, height, rows...], each row ceil(width / 8) bytes, MSB first.
 */
JNIEXPORT jbyteArray JNICALL JNI_FN(readFontBitmap)(JNIEnv* env, jclass clazz, jlong handle, jint subbook,
                                                    jboolean wide, jint fontCode)
{
    (void) clazz;
    EB_Book* book = toBook(handle);
    char bitmap[2 + EB_SIZE_WIDE_FONT_48];
    int width = 0, height = 0;

    EB_Error_Code err = EB_ERR_NO_CUR_FONT;
    LOCK();
    if (book != NULL && selectSubbook(book, NULL, subbook) == 0) {
        err = wide ? eb_wide_font_width(book, &width) : eb_narrow_font_width(book, &width);
        if (err == EB_SUCCESS) {
            err = eb_font_height(book, &height);
        }
        if (err == EB_SUCCESS) {
            err = wide ? eb_wide_font_character_bitmap(book, fontCode, bitmap + 2)
                       : eb_narrow_font_character_bitmap(book, fontCode, bitmap + 2);
        }
    }
    UNLOCK();

    if (err != EB_SUCCESS || width <= 0 || width > 255 || height <= 0 || height > 255) {
        return NULL;
    }
    bitmap[0] = (char) width;
    bitmap[1] = (char) height;
    return toByteArray(env, bitmap, 2 + (size_t) ((width + 7) / 8) * (size_t) height);
}

/* Returns BMP or JPEG data of a color graphic. */
JNIEXPORT jbyteArray JNICALL JNI_FN(readColorGraphic)(JNIEnv* env, jclass clazz, jlong handle, jint subbook,
                                                      jint page, jint offset)
{
    (void) clazz;
    EB_Book* book = toBook(handle);
    jbyteArray result = NULL;
    LOCK();
    if (book != NULL && selectSubbook(book, NULL, subbook) == 0) {
        EB_Position pos = { .page = page, .offset = offset };
        EB_Error_Code err = eb_set_binary_color_graphic(book, &pos);
        if (err == EB_SUCCESS) {
            result = readBinaryData(env, book);
        } else {
            LOGE("eb_set_binary_color_graphic: %s", eb_error_message(err));
        }
    }
    UNLOCK();
    return result;
}

/* Returns a monochrome graphic converted to BMP by libeb. */
JNIEXPORT jbyteArray JNICALL JNI_FN(readMonoGraphic)(JNIEnv* env, jclass clazz, jlong handle, jint subbook,
                                                     jint page, jint offset, jint width, jint height)
{
    (void) clazz;
    EB_Book* book = toBook(handle);
    jbyteArray result = NULL;
    LOCK();
    if (book != NULL && selectSubbook(book, NULL, subbook) == 0) {
        EB_Position pos = { .page = page, .offset = offset };
        EB_Error_Code err = eb_set_binary_mono_graphic(book, &pos, width, height);
        if (err == EB_SUCCESS) {
            result = readBinaryData(env, book);
        } else {
            LOGE("eb_set_binary_mono_graphic: %s", eb_error_message(err));
        }
    }
    UNLOCK();
    return result;
}

/* Returns WAVE data (with RIFF header) between two positions. */
JNIEXPORT jbyteArray JNICALL JNI_FN(readWave)(JNIEnv* env, jclass clazz, jlong handle, jint subbook,
                                              jint startPage, jint startOffset, jint endPage, jint endOffset)
{
    (void) clazz;
    EB_Book* book = toBook(handle);
    jbyteArray result = NULL;
    LOCK();
    if (book != NULL && selectSubbook(book, NULL, subbook) == 0) {
        EB_Position start = { .page = startPage, .offset = startOffset };
        EB_Position end   = { .page = endPage,   .offset = endOffset };
        EB_Error_Code err = eb_set_binary_wave(book, &start, &end);
        if (err == EB_SUCCESS) {
            result = readBinaryData(env, book);
        } else {
            LOGE("eb_set_binary_wave: %s", eb_error_message(err));
        }
    }
    UNLOCK();
    return result;
}

/* Returns the absolute path of a movie file referenced by an entry. */
JNIEXPORT jstring JNICALL JNI_FN(moviePath)(JNIEnv* env, jclass clazz, jlong handle, jint subbook,
                                            jintArray jcodes)
{
    (void) clazz;
    EB_Book* book = toBook(handle);
    if ((*env)->GetArrayLength(env, jcodes) < 4) {
        return NULL;
    }
    jint codes[4];
    (*env)->GetIntArrayRegion(env, jcodes, 0, 4, codes);
    unsigned int argv[4] = { (unsigned) codes[0], (unsigned) codes[1],
                             (unsigned) codes[2], (unsigned) codes[3] };

    char path[EB_MAX_PATH_LENGTH + 1];
    EB_Error_Code err = EB_ERR_NO_CUR_SUB;
    LOCK();
    if (book != NULL && selectSubbook(book, NULL, subbook) == 0) {
        err = eb_compose_movie_path_name(book, argv, path);
    }
    UNLOCK();
    if (err != EB_SUCCESS) {
        return NULL;
    }
    /* Paths are produced by libeb from ASCII file names. */
    return (*env)->NewStringUTF(env, path);
}
