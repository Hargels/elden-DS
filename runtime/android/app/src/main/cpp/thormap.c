// The second screen's native calls (ThorMapArt.java, ThorHudArt.java): Oodle Kraken through liber_dcx.so, the decoder the packer already ships. No libc: it is also built alone for a
// patched APK (clang --target=aarch64-linux-android33 -shared -nostdlib), so only the linker's two calls are used
#include <jni.h>
extern void *dlopen(const char *, int);
extern void *dlsym(void *, const char *);
typedef _Bool (*decode_fn)(const unsigned char *, unsigned long, unsigned char *, unsigned long);
static decode_fn decoder(void) {
    static decode_fn decode;
    if (!decode) { void *h = dlopen("liber_dcx.so", 2); if (h) decode = (decode_fn)dlsym(h, "decode"); }
    return decode;
}
JNIEXPORT jboolean JNICALL Java_dev_nxnative_android_ThorMapArt_kraken(JNIEnv *env, jclass cls, jbyteArray src, jint off, jint len, jbyteArray dst) {
    decode_fn decode = decoder(); (void)cls;
    if (!decode || off < 0 || len < 0 || off > (*env)->GetArrayLength(env, src) - len) return JNI_FALSE;
    jbyte *s = (*env)->GetByteArrayElements(env, src, 0); if (!s) return JNI_FALSE;
    jbyte *d = (*env)->GetByteArrayElements(env, dst, 0);
    jboolean ok = d && decode((unsigned char *)s + off, (unsigned long)len, (unsigned char *)d, (unsigned long)(*env)->GetArrayLength(env, dst)) ? JNI_TRUE : JNI_FALSE;
    if (d) (*env)->ReleaseByteArrayElements(env, dst, d, 0);
    (*env)->ReleaseByteArrayElements(env, src, s, JNI_ABORT);
    return ok;
}

// A large file unpacked outside the Java heap, which the game shares: its pages go back to the system at drop
typedef void *(*map_fn)(void *, unsigned long, int, int, int, long);
typedef int (*unmap_fn)(void *, unsigned long);
static void *libc(const char *name) { static void *h; if (!h) h = dlopen("libc.so", 2); if (!h) h = dlopen("libc.so.6", 2); return h ? dlsym(h, name) : 0; }
JNIEXPORT void JNICALL Java_dev_nxnative_android_ThorHudArt_drop(JNIEnv *env, jclass cls, jlong at, jlong size) {
    unmap_fn unmap = (unmap_fn)libc("munmap"); (void)env; (void)cls;
    if (unmap && at) unmap((void *)at, (unsigned long)size);
}
JNIEXPORT jlong JNICALL Java_dev_nxnative_android_ThorHudArt_unpack(JNIEnv *env, jclass cls, jbyteArray src, jint off, jint len, jlong full) {
    decode_fn decode = decoder(); map_fn map = (map_fn)libc("mmap");
    if (!decode || !map || off < 0 || len < 0 || full <= 0 || full > (1L << 30) || off > (*env)->GetArrayLength(env, src) - len) return 0;
    void *to = map(0, (unsigned long)full, 3, 0x22, -1, 0);   // read and write, private and anonymous
    if ((long)to == -1) return 0;
    jbyte *s = (*env)->GetByteArrayElements(env, src, 0);
    _Bool ok = s && decode((unsigned char *)s + off, (unsigned long)len, (unsigned char *)to, (unsigned long)full);
    if (s) (*env)->ReleaseByteArrayElements(env, src, s, JNI_ABORT);
    if (!ok) { Java_dev_nxnative_android_ThorHudArt_drop(env, cls, (jlong)to, full); return 0; }
    return (jlong)to;
}
JNIEXPORT void JNICALL Java_dev_nxnative_android_ThorHudArt_copy(JNIEnv *env, jclass cls, jlong at, jbyteArray to) {
    (void)cls; (*env)->SetByteArrayRegion(env, to, 0, (*env)->GetArrayLength(env, to), (const jbyte *)at);
}

// One word of the game's written by the system call for it: a place that is gone gives an error, not a crash
typedef long (*writev_fn)(int, const void *, unsigned long, const void *, unsigned long, unsigned long);
typedef int (*getpid_fn)(void);
JNIEXPORT jint JNICALL Java_dev_nxnative_android_ThorGear_poke(JNIEnv *env, jclass cls, jlong at, jint value) {
    writev_fn put = (writev_fn)libc("process_vm_writev"); getpid_fn me = (getpid_fn)libc("getpid"); (void)env; (void)cls;
    struct { void *p; unsigned long n; } from = { &value, 4 }, to = { (void *)at, 4 };
    return put && me ? (jint)put(me(), &from, 1, &to, 1, 0) : -2;
}
