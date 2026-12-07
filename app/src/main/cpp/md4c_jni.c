/*
 * JNI bridge exposing md4c (vendored under app/src/main/cpp/md4c, MIT license)
 * to the shared Kotlin markdown pipeline. Attached to the existing `native-lib`
 * shared library, which the app process loads at startup.
 */
#include <jni.h>
#include <stddef.h>
#include <stdlib.h>
#include <string.h>

#include "md4c/md4c-html.h"

extern void md_html_set_footnote_attribute_resolver(const char* (*resolver)(const char* kind, unsigned id));

typedef struct {
    char* data;
    size_t size;
    size_t capacity;
} HtmlBuffer;

static int html_buffer_append(HtmlBuffer* buffer, const char* text, MD_SIZE size) {
    if (buffer->size + (size_t) size + 1 > buffer->capacity) {
        size_t newCapacity = buffer->capacity == 0 ? 4096 : buffer->capacity;
        while (buffer->size + (size_t) size + 1 > newCapacity) {
            newCapacity *= 2;
        }
        char* grown = realloc(buffer->data, newCapacity);
        if (grown == NULL) {
            return -1;
        }
        buffer->data = grown;
        buffer->capacity = newCapacity;
    }
    memcpy(buffer->data + buffer->size, text, size);
    buffer->size += size;
    return 0;
}

static void html_buffer_chunk(const MD_CHAR* text, MD_SIZE size, void* userdata) {
    html_buffer_append((HtmlBuffer*) userdata, text, size);
}

/*
 * md4c's HTML renderer treats every markdown footnote reference and definition as a
 * semantic note, which the reader uses to classify note links before resolving and
 * rendering them. The renderer asks this resolver for the attribute text of those tags
 * (kind "a" with the matched reference id, kind "li" with the definition id) before
 * writing them.
 */
static JNIEnv* g_footnote_env = NULL;
static jobject g_footnote_hook = NULL;
static jclass g_footnote_hook_class = NULL;
static jmethodID g_footnote_resolve = NULL;

static void footnote_bridge_release(void) {
    if (g_footnote_env != NULL) {
        if (g_footnote_hook != NULL) {
            (*g_footnote_env)->DeleteLocalRef(g_footnote_env, g_footnote_hook);
        }
        if (g_footnote_hook_class != NULL) {
            (*g_footnote_env)->DeleteLocalRef(g_footnote_env, g_footnote_hook_class);
        }
    }
    g_footnote_env = NULL;
    g_footnote_hook = NULL;
    g_footnote_hook_class = NULL;
    g_footnote_resolve = NULL;
}

static const char* footnote_bridge_resolve(const char* kind, unsigned id) {
    static char attribute[256];
    jstring j_kind;
    jstring j_resolved;
    const char* utf8;

    if (g_footnote_env == NULL || g_footnote_hook == NULL || g_footnote_resolve == NULL) {
        return NULL;
    }
    j_kind = (*g_footnote_env)->NewStringUTF(g_footnote_env, kind);
    if (j_kind == NULL) {
        return NULL;
    }
    j_resolved = (jstring) (*g_footnote_env)->CallObjectMethod(
            g_footnote_env, g_footnote_hook, g_footnote_resolve, j_kind, (jint) id);
    (*g_footnote_env)->DeleteLocalRef(g_footnote_env, j_kind);
    if ((*g_footnote_env)->ExceptionCheck(g_footnote_env)) {
        (*g_footnote_env)->ExceptionClear(g_footnote_env);
        return NULL;
    }
    if (j_resolved == NULL) {
        return NULL;
    }
    utf8 = (*g_footnote_env)->GetStringUTFChars(g_footnote_env, j_resolved, NULL);
    if (utf8 == NULL || strlen(utf8) >= sizeof(attribute)) {
        if (utf8 != NULL) {
            (*g_footnote_env)->ReleaseStringUTFChars(g_footnote_env, j_resolved, utf8);
        }
        (*g_footnote_env)->DeleteLocalRef(g_footnote_env, j_resolved);
        return NULL;
    }
    /* The renderer consumes the answer before this call returns, so a static buffer is safe. */
    strcpy(attribute, utf8);
    (*g_footnote_env)->ReleaseStringUTFChars(g_footnote_env, j_resolved, utf8);
    (*g_footnote_env)->DeleteLocalRef(g_footnote_env, j_resolved);
    return attribute;
}
JNIEXPORT jstring JNICALL
Java_com_aryan_reader_shared_docparse_Md4cJni_markdownToHtml(
        JNIEnv* env, jobject thiz, jstring markdown, jint flags, jobject footnoteHook) {
    (void) thiz;
    if (markdown == NULL) {
        return NULL;
    }

    const char* utf8 = (*env)->GetStringUTFChars(env, markdown, NULL);
    if (utf8 == NULL) {
        return NULL;
    }
    MD_SIZE byteLength = (MD_SIZE) (*env)->GetStringUTFLength(env, markdown);

    /* The hook supplies the attribute text of footnote reference/definition tags. */
    g_footnote_env = env;
    g_footnote_hook = footnoteHook;
    g_footnote_hook_class = footnoteHook != NULL ? (*env)->GetObjectClass(env, footnoteHook) : NULL;
    g_footnote_resolve = g_footnote_hook_class != NULL
            ? (*env)->GetMethodID(env, g_footnote_hook_class, "resolve", "(Ljava/lang/String;I)Ljava/lang/String;")
            : NULL;
    md_html_set_footnote_attribute_resolver(
            g_footnote_resolve != NULL ? footnote_bridge_resolve : NULL);

    HtmlBuffer buffer = {NULL, 0, 0};
    int status = md_html(utf8, byteLength, html_buffer_chunk, &buffer, (unsigned) flags, 0);
    md_html_set_footnote_attribute_resolver(NULL);
    footnote_bridge_release();
    (*env)->ReleaseStringUTFChars(env, markdown, utf8);

    if (status != 0) {
        free(buffer.data);
        return NULL;
    }

    jstring result;
    if (buffer.data == NULL) {
        result = (*env)->NewStringUTF(env, "");
    } else {
        buffer.data[buffer.size] = '\0';
        result = (*env)->NewStringUTF(env, buffer.data);
    }
    free(buffer.data);
    return result;
}
