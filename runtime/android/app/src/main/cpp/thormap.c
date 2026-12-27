// The second screen's one native call (ThorMapArt.java): Oodle Kraken through liber_dcx.so, the decoder the packer already ships. No libc: it is also built alone for a patched APK
// (clang --target=aarch64-linux-android33 -shared -nostdlib), so only the linker's two calls are used
#include <jni.h>
extern void *dlopen(const char *, int);
extern void *dlsym(void *, const char *);
typedef _Bool (*decode_fn)(const unsigned char *, unsigned long, unsigned char *, unsigned long);
JNIEXPORT jboolean JNICALL Java_dev_nxnative_android_ThorMapArt_kraken(JNIEnv *env, jclass cls, jbyteArray src, jint off, jint len, jbyteArray dst) {
    static decode_fn decode; (void)cls;
    if (!decode) { void *h = dlopen("liber_dcx.so", 2); if (h) decode = (decode_fn)dlsym(h, "decode"); }
    if (!decode || off < 0 || len < 0 || off > (*env)->GetArrayLength(env, src) - len) return JNI_FALSE;
    jbyte *s = (*env)->GetByteArrayElements(env, src, 0); if (!s) return JNI_FALSE;
    jbyte *d = (*env)->GetByteArrayElements(env, dst, 0);
    jboolean ok = d && decode((unsigned char *)s + off, (unsigned long)len, (unsigned char *)d, (unsigned long)(*env)->GetArrayLength(env, dst)) ? JNI_TRUE : JNI_FALSE;
    if (d) (*env)->ReleaseByteArrayElements(env, dst, d, 0);
    (*env)->ReleaseByteArrayElements(env, src, s, JNI_ABORT);
    return ok;
}
