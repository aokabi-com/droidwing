#ifndef DROIDWING_LOG_H
#define DROIDWING_LOG_H

#define LOG_TAG "DroidWingEb"

#ifdef __ANDROID__
#include <android/log.h>
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#else
/* Host build (JVM unit tests). */
#include <stdio.h>
#define LOGE(...) (fprintf(stderr, "E/" LOG_TAG ": " __VA_ARGS__), fputc('\n', stderr))
#define LOGW(...) (fprintf(stderr, "W/" LOG_TAG ": " __VA_ARGS__), fputc('\n', stderr))
#endif

#endif /* DROIDWING_LOG_H */
