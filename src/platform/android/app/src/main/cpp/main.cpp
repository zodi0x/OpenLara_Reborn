#include <jni.h>
#include <android/log.h>
#include <sys/time.h>
#include <stdio.h>
#include <math.h>
#include <pthread.h>
#include <cstring>
#include <SLES/OpenSLES.h>
#include <SLES/OpenSLES_Android.h>

#include "game.h"

#define JNI_METHOD(return_type, method_name) \
  JNIEXPORT return_type JNICALL              \
      Java_com_zodi0x_openlara_Wrapper_##method_name

// timing
time_t startTime;

int osGetTimeMS() {
    timeval t;
    gettimeofday(&t, NULL);
    return int((t.tv_sec - startTime) * 1000 + t.tv_usec / 1000);
}

// sound
#define          SND_FRAMES 1176

Sound::Frame     sndBuf[2][SND_FRAMES];
int              sndBufIndex;

SLObjectItf      sndEngine;
SLObjectItf      sndOutput;
SLObjectItf      sndPlayer;
SLBufferQueueItf sndQueue = NULL;
SLPlayItf        sndPlay  = NULL;

void sndFill(SLBufferQueueItf bq, void *context) {
    if (!sndQueue) return;
    Sound::fill(sndBuf[sndBufIndex ^= 1], SND_FRAMES);
    (*sndQueue)->Enqueue(sndQueue, sndBuf[sndBufIndex], SND_FRAMES * sizeof(Sound::Frame));
}

void sndSetState(bool active) {
    if (!sndPlay) return;
    (*sndPlay)->SetPlayState(sndPlay, active ? SL_PLAYSTATE_PLAYING : SL_PLAYSTATE_PAUSED);
}

void sndInit() {
    slCreateEngine(&sndEngine, 0, NULL, 0, NULL, NULL);
    (*sndEngine)->Realize(sndEngine, SL_BOOLEAN_FALSE);

    SLEngineItf engine;

    (*sndEngine)->GetInterface(sndEngine, SL_IID_ENGINE, &engine);
    (*engine)->CreateOutputMix(engine, &sndOutput, 0, NULL, NULL);
    (*sndOutput)->Realize(sndOutput, SL_BOOLEAN_FALSE);

    SLDataFormat_PCM bufFormat;
    bufFormat.formatType    = SL_DATAFORMAT_PCM;
    bufFormat.numChannels   = 2;
    bufFormat.samplesPerSec = SL_SAMPLINGRATE_44_1;
    bufFormat.bitsPerSample = SL_PCMSAMPLEFORMAT_FIXED_16;
    bufFormat.containerSize = SL_PCMSAMPLEFORMAT_FIXED_16;
    bufFormat.channelMask   = SL_SPEAKER_FRONT_LEFT | SL_SPEAKER_FRONT_RIGHT ;
    bufFormat.endianness    = SL_BYTEORDER_LITTLEENDIAN;

    SLDataLocator_AndroidSimpleBufferQueue bufLocator;
    bufLocator.locatorType = SL_DATALOCATOR_ANDROIDSIMPLEBUFFERQUEUE;
    bufLocator.numBuffers  = 2;
    
    SLDataLocator_OutputMix snkLocator;
    snkLocator.locatorType = SL_DATALOCATOR_OUTPUTMIX;
    snkLocator.outputMix   = sndOutput;

    SLDataSource audioSrc;
    audioSrc.pLocator = &bufLocator;
    audioSrc.pFormat  = &bufFormat;

    SLDataSink audioSnk;
    audioSnk.pLocator = &snkLocator;
    audioSnk.pFormat  = NULL;

    SLInterfaceID audioInt[] = { SL_IID_BUFFERQUEUE, SL_IID_PLAY  };
    SLboolean     audioReq[] = { SL_BOOLEAN_TRUE, SL_BOOLEAN_TRUE };

    (*engine)->CreateAudioPlayer(engine, &sndPlayer, &audioSrc, &audioSnk, 2, audioInt, audioReq);
    (*sndPlayer)->Realize(sndPlayer, SL_BOOLEAN_FALSE);
    (*sndPlayer)->GetInterface(sndPlayer, SL_IID_BUFFERQUEUE, &sndQueue);
    (*sndPlayer)->GetInterface(sndPlayer, SL_IID_PLAY, &sndPlay);
    (*sndQueue)->RegisterCallback(sndQueue, sndFill, NULL);

    sndBufIndex = 1;
    sndFill(sndQueue, NULL);
    sndFill(sndQueue, NULL);
}

void sndFree() {
    if (sndPlayer) (*sndPlayer)->Destroy(sndPlayer);
    if (sndOutput) (*sndOutput)->Destroy(sndOutput);
    if (sndEngine) (*sndEngine)->Destroy(sndEngine);
    sndPlayer = sndOutput = sndEngine = NULL;
    sndQueue = NULL;
    sndPlay  = NULL;
}


// joystick
JavaVM    *gJvm           = NULL;
jobject    gWrapper       = NULL;
jmethodID  gVibrateMethod = NULL;
bool       gJoyConnected[INPUT_JOY_COUNT] = { false, false, false, false };

bool osJoyReady(int index) {
    if (index < 0 || index >= INPUT_JOY_COUNT) return false;
    return gJoyConnected[index];
}

void osJoyVibrate(int index, float L, float R) {
    if (!gJvm || !gWrapper || !gVibrateMethod) return;
    if (index < 0 || index >= INPUT_JOY_COUNT) return;

    JNIEnv *env = NULL;
    bool attached = false;
    jint res = gJvm->GetEnv((void**)&env, JNI_VERSION_1_6);
    if (res == JNI_EDETACHED) {
        if (gJvm->AttachCurrentThread(&env, NULL) != JNI_OK || !env) return;
        attached = true;
    } else if (res != JNI_OK || !env) {
        return;
    }

    float l = L < 0.0f ? 0.0f : (L > 1.0f ? 1.0f : L);
    float r = R < 0.0f ? 0.0f : (R > 1.0f ? 1.0f : R);
    env->CallVoidMethod(gWrapper, gVibrateMethod, (jint)index, (jfloat)l, (jfloat)r);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
    }

    if (attached) {
        gJvm->DetachCurrentThread();
    }
}

extern "C" {

JNI_METHOD(void, nativeInit)(JNIEnv* env, jobject obj, jstring jcontentDir, jstring jcacheDir, jint langId, jstring jlevelFile, jboolean juseEasyStart) {
    env->GetJavaVM(&gJvm);
    if (gWrapper) {
        env->DeleteGlobalRef(gWrapper);
        gWrapper = NULL;
    }
    gWrapper = env->NewGlobalRef(obj);
    jclass cls = env->GetObjectClass(obj);
    gVibrateMethod = cls ? env->GetMethodID(cls, "onVibrate", "(IFF)V") : NULL;
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        gVibrateMethod = NULL;
    }
    if (cls) env->DeleteLocalRef(cls);

    timeval t;
    gettimeofday(&t, NULL);
    startTime = t.tv_sec;	

    const char* str;

    cacheDir[0] = saveDir[0] = contentDir[0] = 0;
    Core::defLang = langId;

    str = env->GetStringUTFChars(jcontentDir, NULL);
    strcat(contentDir, str);
    env->ReleaseStringUTFChars(jcontentDir, str);

    str = env->GetStringUTFChars(jcacheDir, NULL);
    strcat(cacheDir, str);
    env->ReleaseStringUTFChars(jcacheDir, str);

    strcpy(saveDir, contentDir);

    sndInit();

    glGetIntegerv(GL_FRAMEBUFFER_BINDING, (GLint*)&GAPI::defaultFBO);
    if (jlevelFile != NULL) {
        const char* lvl = env->GetStringUTFChars(jlevelFile, NULL);
        if (lvl && lvl[0]) {
            TR::useEasyStart = (juseEasyStart != JNI_FALSE);
            Game::init(lvl);
        } else {
            Game::init();
        }
        env->ReleaseStringUTFChars(jlevelFile, lvl);
    } else {
        Game::init();
    }
}

JNI_METHOD(void, nativeFree)(JNIEnv* env, jobject obj) {
    Game::deinit();
    sndFree();
    if (gWrapper) {
        env->DeleteGlobalRef(gWrapper);
        gWrapper = NULL;
    }
    gVibrateMethod = NULL;
}

JNI_METHOD(void, nativeReset)(JNIEnv* env) {
//  core->reset();
}

JNI_METHOD(void, nativeUpdate)(JNIEnv* env) {
    glGetIntegerv(GL_FRAMEBUFFER_BINDING, (GLint*)&GAPI::defaultFBO);

    Game::update();
}

JNI_METHOD(void, nativeFrameBegin)(JNIEnv* env) {
    Game::frameBegin();
}

JNI_METHOD(void, nativeFrameEnd)(JNIEnv* env) {
    Core::setBlendMode(bmNone);
    Core::validateRenderState();

    Game::frameEnd();
    Core::reset();
}

JNI_METHOD(void, nativeFrameRender)(JNIEnv* env) {
    Game::frameRender();
    Core::reset();
}

JNI_METHOD(void, nativeResize)(JNIEnv* env, jobject obj, jint x, jint y, jint w, jint h) {
    Core::viewportDef = short4(x, y, w, h);
    Core::x      = x;
    Core::y      = y;
    Core::width  = w;
    Core::height = h;
}

float DeadZone(float x) {
    return fabsf(x) < 0.2f ? 0.0f : x;
}

float TriggerDeadZone(float x) {
    return x < 0.05f ? 0.0f : (x > 1.0f ? 1.0f : x);
}

InputKey keyToInputKey(int code) {
    int codes[] = {
        21, 22, 19, 20, 62, 61, 66, 111, 59, 113, 57,
        7, 8, 9, 10, 11, 12, 13, 14, 15, 16,
        29, 30, 31, 32, 33, 34, 35, 36, 37, 38, 39, 40, 41,
        42, 43, 44, 45, 46, 47, 48, 49, 50, 51, 52, 53, 54,
    };

    for (size_t i = 0; i < sizeof(codes) / sizeof(codes[0]); i++)
        if (codes[i] == code)
            return (InputKey)(ikLeft + i);
    return ikNone;
}

JNI_METHOD(void, nativeJoyConnected)(JNIEnv* env, jobject obj, jint index, jboolean connected) {
    if (index < 0 || index >= INPUT_JOY_COUNT) return;
    bool isConn = (connected != JNI_FALSE);
    gJoyConnected[index] = isConn;
    if (!isConn) {
        Input::setJoyPos(index, jkL, vec2(0.0f, 0.0f));
        Input::setJoyPos(index, jkR, vec2(0.0f, 0.0f));
        Input::setJoyPos(index, jkLT, vec2(0.0f, 0.0f));
        Input::setJoyPos(index, jkRT, vec2(0.0f, 0.0f));
        for (int k = jkA; k < jkMAX; k++) {
            Input::setJoyDown(index, JoyKey(k), false);
        }
    }
}

JNI_METHOD(void, nativeCancelTouches)(JNIEnv* env, jobject obj) {
    for (int i = 0; i < 6; i++) {
        Input::setDown(InputKey(ikTouchA + i), false);
    }
}

JNI_METHOD(void, nativeTouch)(JNIEnv* env, jobject obj, jint id, jint state, jfloat x, jfloat y) {
// gamepad / keyboard
    if (state < 0) {
        if (state <= -3 && (id < 0 || id >= INPUT_JOY_COUNT)) return;
        switch (state) {
            case -3 : Input::setJoyPos(id, jkL,  vec2(DeadZone(x), DeadZone(y))); break;
            case -4 : Input::setJoyPos(id, jkR,  vec2(DeadZone(x), DeadZone(y))); break;
            case -5 : Input::setJoyPos(id, jkLT, vec2(TriggerDeadZone(x), 0.0f)); break;
            case -6 : Input::setJoyPos(id, jkRT, vec2(TriggerDeadZone(x), 0.0f)); break;
            default : {
                int btn = int(x);
                if (btn < 0) {
                    if (id < 0 || id >= INPUT_JOY_COUNT) return;
                    int joyKey = jkNone - btn;
                    if (joyKey > jkNone && joyKey < jkMAX)
                        Input::setJoyDown(id, JoyKey(joyKey), state != -1);
                } else {
                    Input::setDown(keyToInputKey(btn), state != -1);
                }
            }
        }
        return;
    }

// touch
    InputKey key = Input::getTouch(id);
    if (key == ikNone) return;
    Input::setPos(key, vec2(x, y));
    if (state == 1 || state == 2)
        Input::setDown(key, state == 2);
}

JNI_METHOD(void, nativeSoundState)(JNIEnv* env, jobject obj, jboolean active) {
    sndSetState(active);
}

}
