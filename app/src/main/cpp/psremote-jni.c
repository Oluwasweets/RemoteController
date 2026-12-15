// JNI bridge between the Kotlin app and chiaki-lib (PS5 Remote Play protocol).
// Sessions are opened in controller-only mode: audio and video are disabled, so the PS5
// keeps showing everything on the TV and the phone only sends button input.
#include <jni.h>
#include <android/log.h>
#include <stdbool.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include <chiaki/common.h>
#include <chiaki/log.h>
#include <chiaki/regist.h>
#include <chiaki/session.h>
#include <chiaki/controller.h>

#define TAG "PSRemote-native"

static JavaVM *g_vm;

JNIEXPORT jint JNI_OnLoad(JavaVM *vm, void *reserved)
{
	(void)reserved;
	g_vm = vm;
	return JNI_VERSION_1_6;
}

static JNIEnv *attach_env(bool *attached)
{
	JNIEnv *env = NULL;
	*attached = false;
	if((*g_vm)->GetEnv(g_vm, (void **)&env, JNI_VERSION_1_6) == JNI_EDETACHED)
	{
		if((*g_vm)->AttachCurrentThread(g_vm, &env, NULL) != JNI_OK)
			return NULL;
		*attached = true;
	}
	return env;
}

static void detach_env(bool attached)
{
	if(attached)
		(*g_vm)->DetachCurrentThread(g_vm);
}

static void log_cb(ChiakiLogLevel level, const char *msg, void *user)
{
	(void)user;
	int prio;
	switch(level)
	{
		case CHIAKI_LOG_ERROR: prio = ANDROID_LOG_ERROR; break;
		case CHIAKI_LOG_WARNING: prio = ANDROID_LOG_WARN; break;
		case CHIAKI_LOG_INFO: prio = ANDROID_LOG_INFO; break;
		case CHIAKI_LOG_VERBOSE: prio = ANDROID_LOG_VERBOSE; break;
		default: prio = ANDROID_LOG_DEBUG; break;
	}
	__android_log_print(prio, TAG, "%s", msg);
}

static jstring new_string_or_null(JNIEnv *env, const char *s)
{
	return s ? (*env)->NewStringUTF(env, s) : NULL;
}

static jbyteArray new_byte_array(JNIEnv *env, const void *data, size_t size)
{
	jbyteArray arr = (*env)->NewByteArray(env, (jsize)size);
	(*env)->SetByteArrayRegion(env, arr, 0, (jsize)size, (const jbyte *)data);
	return arr;
}

static bool copy_byte_array(JNIEnv *env, jbyteArray arr, void *dst, size_t size)
{
	if(!arr || (size_t)(*env)->GetArrayLength(env, arr) != size)
		return false;
	(*env)->GetByteArrayRegion(env, arr, 0, (jsize)size, (jbyte *)dst);
	return true;
}

#define JNI_FN(name) Java_com_psremote_remoteplay_ChiakiNative_##name

JNIEXPORT jstring JNICALL JNI_FN(nativeInit)(JNIEnv *env, jobject thiz)
{
	(void)thiz;
	ChiakiErrorCode err = chiaki_lib_init();
	return err == CHIAKI_ERR_SUCCESS ? NULL : (*env)->NewStringUTF(env, chiaki_error_string(err));
}

// ------------------------------------------------------------------------------------------
// Registration (pairing with the PIN shown under Settings > System > Remote Play > Link Device)
// ------------------------------------------------------------------------------------------

typedef struct
{
	ChiakiLog log;
	ChiakiRegist regist;
	jobject callback; // global ref, has onRegistResult(ZLjava/lang/String;[B[BLjava/lang/String;)V
} Regist;

static void regist_cb(ChiakiRegistEvent *event, void *user)
{
	Regist *r = user;
	bool attached;
	JNIEnv *env = attach_env(&attached);
	if(!env)
		return;
	jclass cls = (*env)->GetObjectClass(env, r->callback);
	jmethodID method = (*env)->GetMethodID(env, cls, "onRegistResult", "(ZLjava/lang/String;[B[BLjava/lang/String;)V");

	if(event->type == CHIAKI_REGIST_EVENT_TYPE_FINISHED_SUCCESS && event->registered_host)
	{
		ChiakiRegisteredHost *h = event->registered_host;
		char nickname[sizeof(h->server_nickname) + 1];
		memcpy(nickname, h->server_nickname, sizeof(h->server_nickname));
		nickname[sizeof(h->server_nickname)] = '\0';
		jbyteArray regist_key = new_byte_array(env, h->rp_regist_key, sizeof(h->rp_regist_key));
		jbyteArray rp_key = new_byte_array(env, h->rp_key, sizeof(h->rp_key));
		jstring nick = (*env)->NewStringUTF(env, nickname);
		(*env)->CallVoidMethod(env, r->callback, method, JNI_TRUE, NULL, regist_key, rp_key, nick);
	}
	else
	{
		const char *msg = event->type == CHIAKI_REGIST_EVENT_TYPE_FINISHED_CANCELED ? "Canceled" : "Registration failed";
		jstring jmsg = (*env)->NewStringUTF(env, msg);
		(*env)->CallVoidMethod(env, r->callback, method, JNI_FALSE, jmsg, NULL, NULL, NULL);
	}
	if((*env)->ExceptionCheck(env))
		(*env)->ExceptionClear(env);
	(*env)->DeleteLocalRef(env, cls);
	detach_env(attached);
}

JNIEXPORT jlong JNICALL JNI_FN(registStart)(JNIEnv *env, jobject thiz, jstring host, jbyteArray psn_account_id,
		jint pin, jboolean broadcast, jobject callback)
{
	(void)thiz;
	Regist *r = calloc(1, sizeof(Regist));
	if(!r)
		return 0;
	chiaki_log_init(&r->log, CHIAKI_LOG_ALL & ~CHIAKI_LOG_VERBOSE, log_cb, NULL);
	r->callback = (*env)->NewGlobalRef(env, callback);

	ChiakiRegistInfo info;
	memset(&info, 0, sizeof(info));
	info.target = CHIAKI_TARGET_PS5_1;
	info.broadcast = broadcast;
	info.psn_online_id = NULL;
	if(!copy_byte_array(env, psn_account_id, info.psn_account_id, sizeof(info.psn_account_id)))
	{
		(*env)->DeleteGlobalRef(env, r->callback);
		free(r);
		return 0;
	}
	info.pin = (uint32_t)pin;
	info.console_pin = 0;
	info.holepunch_info = NULL;
	info.rudp = NULL;
	info.host = (*env)->GetStringUTFChars(env, host, NULL);

	ChiakiErrorCode err = chiaki_regist_start(&r->regist, &r->log, &info, regist_cb, r);
	(*env)->ReleaseStringUTFChars(env, host, info.host);
	if(err != CHIAKI_ERR_SUCCESS)
	{
		__android_log_print(ANDROID_LOG_ERROR, TAG, "chiaki_regist_start failed: %s", chiaki_error_string(err));
		(*env)->DeleteGlobalRef(env, r->callback);
		free(r);
		return 0;
	}
	return (jlong)(intptr_t)r;
}

JNIEXPORT void JNICALL JNI_FN(registStop)(JNIEnv *env, jobject thiz, jlong handle)
{
	(void)env; (void)thiz;
	Regist *r = (Regist *)(intptr_t)handle;
	if(r)
		chiaki_regist_stop(&r->regist);
}

// Must not be called from inside onRegistResult (it joins the registration thread).
JNIEXPORT void JNICALL JNI_FN(registFree)(JNIEnv *env, jobject thiz, jlong handle)
{
	(void)thiz;
	Regist *r = (Regist *)(intptr_t)handle;
	if(!r)
		return;
	chiaki_regist_fini(&r->regist);
	(*env)->DeleteGlobalRef(env, r->callback);
	free(r);
}

// ------------------------------------------------------------------------------------------
// Controller-only Remote Play session
// ------------------------------------------------------------------------------------------

typedef struct
{
	ChiakiLog log;
	ChiakiSession session;
	char *host;
	jobject callback; // global ref, has onSessionEvent(IILjava/lang/String;)V
} Session;

static bool video_sample_cb(uint8_t *buf, size_t buf_size, int32_t frames_lost, bool frame_recovered, void *user)
{
	// Video is disabled for this session; nothing to decode.
	(void)buf; (void)buf_size; (void)frames_lost; (void)frame_recovered; (void)user;
	return true;
}

static void session_event_cb(ChiakiEvent *event, void *user)
{
	Session *s = user;
	jint arg = 0;
	const char *text = NULL;
	char quit_buf[512];

	switch(event->type)
	{
		case CHIAKI_EVENT_CONNECTED:
			break;
		case CHIAKI_EVENT_LOGIN_PIN_REQUEST:
			arg = event->login_pin_request.pin_incorrect ? 1 : 0;
			break;
		case CHIAKI_EVENT_KEYBOARD_OPEN:
		case CHIAKI_EVENT_KEYBOARD_TEXT_CHANGE:
			text = event->keyboard.text_str;
			break;
		case CHIAKI_EVENT_KEYBOARD_REMOTE_CLOSE:
			break;
		case CHIAKI_EVENT_QUIT:
			arg = (jint)event->quit.reason;
			snprintf(quit_buf, sizeof(quit_buf), "%s%s%s", chiaki_quit_reason_string(event->quit.reason),
					event->quit.reason_str ? ": " : "", event->quit.reason_str ? event->quit.reason_str : "");
			text = quit_buf;
			break;
		default:
			return; // rumble, LEDs, haptics etc. are irrelevant for a remote
	}

	bool attached;
	JNIEnv *env = attach_env(&attached);
	if(!env)
		return;
	jclass cls = (*env)->GetObjectClass(env, s->callback);
	jmethodID method = (*env)->GetMethodID(env, cls, "onSessionEvent", "(IILjava/lang/String;)V");
	jstring jtext = new_string_or_null(env, text);
	(*env)->CallVoidMethod(env, s->callback, method, (jint)event->type, arg, jtext);
	if((*env)->ExceptionCheck(env))
		(*env)->ExceptionClear(env);
	if(jtext)
		(*env)->DeleteLocalRef(env, jtext);
	(*env)->DeleteLocalRef(env, cls);
	detach_env(attached);
}

// The PS5 reports when it is showing content that may not be streamed (Netflix, Blu-ray…).
// chiaki calls this unconditionally, so it must be set even though we never show video.
#define PSREMOTE_EVENT_CANT_DISPLAY 100

static void cantdisplay_cb(void *user, bool cant_display)
{
	Session *s = user;
	bool attached;
	JNIEnv *env = attach_env(&attached);
	if(!env)
		return;
	jclass cls = (*env)->GetObjectClass(env, s->callback);
	jmethodID method = (*env)->GetMethodID(env, cls, "onSessionEvent", "(IILjava/lang/String;)V");
	(*env)->CallVoidMethod(env, s->callback, method, (jint)PSREMOTE_EVENT_CANT_DISPLAY, cant_display ? 1 : 0, NULL);
	if((*env)->ExceptionCheck(env))
		(*env)->ExceptionClear(env);
	(*env)->DeleteLocalRef(env, cls);
	detach_env(attached);
}

JNIEXPORT jlong JNICALL JNI_FN(sessionCreate)(JNIEnv *env, jobject thiz, jstring host, jbyteArray regist_key,
		jbyteArray morning, jbyteArray psn_account_id, jobject callback)
{
	(void)thiz;
	Session *s = calloc(1, sizeof(Session));
	if(!s)
		return 0;
	chiaki_log_init(&s->log, CHIAKI_LOG_ALL & ~CHIAKI_LOG_VERBOSE, log_cb, NULL);

	ChiakiConnectInfo info;
	memset(&info, 0, sizeof(info));
	info.ps5 = true;
	const char *host_chars = (*env)->GetStringUTFChars(env, host, NULL);
	s->host = strdup(host_chars);
	(*env)->ReleaseStringUTFChars(env, host, host_chars);
	info.host = s->host;
	if(!s->host
			|| !copy_byte_array(env, regist_key, info.regist_key, sizeof(info.regist_key))
			|| !copy_byte_array(env, morning, info.morning, sizeof(info.morning))
			|| !copy_byte_array(env, psn_account_id, info.psn_account_id, sizeof(info.psn_account_id)))
	{
		free(s->host);
		free(s);
		return 0;
	}
	chiaki_connect_video_profile_preset(&info.video_profile, CHIAKI_VIDEO_RESOLUTION_PRESET_360p, CHIAKI_VIDEO_FPS_PRESET_30);
	info.video_profile_auto_downgrade = true;
	info.enable_keyboard = true;
	info.enable_dualsense = false;
	info.audio_video_disabled = CHIAKI_AUDIO_VIDEO_DISABLED;
	info.auto_regist = false;
	info.holepunch_session = NULL;
	info.rudp_sock = NULL;
	info.packet_loss_max = 0.05;
	info.enable_idr_on_fec_failure = false;

	ChiakiErrorCode err = chiaki_session_init(&s->session, &info, &s->log);
	if(err != CHIAKI_ERR_SUCCESS)
	{
		__android_log_print(ANDROID_LOG_ERROR, TAG, "chiaki_session_init failed: %s", chiaki_error_string(err));
		free(s->host);
		free(s);
		return 0;
	}
	s->callback = (*env)->NewGlobalRef(env, callback);
	chiaki_session_set_event_cb(&s->session, session_event_cb, s);
	chiaki_session_set_video_sample_cb(&s->session, video_sample_cb, s);
	ChiakiCtrlDisplaySink display_sink = { .user = s, .cantdisplay_cb = cantdisplay_cb };
	chiaki_session_ctrl_set_display_sink(&s->session, &display_sink);
	return (jlong)(intptr_t)s;
}

#define SESSION(h) ((Session *)(intptr_t)(h))

JNIEXPORT jstring JNICALL JNI_FN(sessionStart)(JNIEnv *env, jobject thiz, jlong handle)
{
	(void)thiz;
	ChiakiErrorCode err = chiaki_session_start(&SESSION(handle)->session);
	return err == CHIAKI_ERR_SUCCESS ? NULL : (*env)->NewStringUTF(env, chiaki_error_string(err));
}

JNIEXPORT void JNICALL JNI_FN(sessionStop)(JNIEnv *env, jobject thiz, jlong handle)
{
	(void)env; (void)thiz;
	chiaki_session_stop(&SESSION(handle)->session);
}

// Joins the session thread: call only after sessionStop or after a QUIT event, never from a callback.
JNIEXPORT void JNICALL JNI_FN(sessionFree)(JNIEnv *env, jobject thiz, jlong handle, jboolean started)
{
	(void)thiz;
	Session *s = SESSION(handle);
	if(!s)
		return;
	if(started)
		chiaki_session_join(&s->session);
	chiaki_session_fini(&s->session);
	(*env)->DeleteGlobalRef(env, s->callback);
	free(s->host);
	free(s);
}

/*
 * Full controller state. touches holds up to CHIAKI_CONTROLLER_TOUCHES_MAX triples of
 * (id, x, y); id -1 means that finger is up. Touchpad coordinates are 0..1919 x 0..1079.
 */
JNIEXPORT void JNICALL JNI_FN(sessionSetControllerState)(JNIEnv *env, jobject thiz, jlong handle,
		jint buttons, jint l2, jint r2, jint lx, jint ly, jint rx, jint ry, jintArray touches)
{
	(void)thiz;
	ChiakiControllerState state;
	chiaki_controller_state_set_idle(&state);
	state.buttons = (uint32_t)buttons;
	state.l2_state = (uint8_t)l2;
	state.r2_state = (uint8_t)r2;
	state.left_x = (int16_t)lx;
	state.left_y = (int16_t)ly;
	state.right_x = (int16_t)rx;
	state.right_y = (int16_t)ry;
	if(touches)
	{
		jint t[3 * CHIAKI_CONTROLLER_TOUCHES_MAX];
		jsize n = (*env)->GetArrayLength(env, touches);
		if(n > 3 * CHIAKI_CONTROLLER_TOUCHES_MAX)
			n = 3 * CHIAKI_CONTROLLER_TOUCHES_MAX;
		(*env)->GetIntArrayRegion(env, touches, 0, n, t);
		for(jsize i = 0; i * 3 + 2 < n; i++)
		{
			state.touches[i].id = (int8_t)t[i * 3];
			state.touches[i].x = (uint16_t)t[i * 3 + 1];
			state.touches[i].y = (uint16_t)t[i * 3 + 2];
		}
	}
	chiaki_session_set_controller_state(&SESSION(handle)->session, &state);
}

JNIEXPORT void JNICALL JNI_FN(sessionSetLoginPin)(JNIEnv *env, jobject thiz, jlong handle, jstring pin)
{
	(void)thiz;
	const char *chars = (*env)->GetStringUTFChars(env, pin, NULL);
	chiaki_session_set_login_pin(&SESSION(handle)->session, (const uint8_t *)chars, strlen(chars));
	(*env)->ReleaseStringUTFChars(env, pin, chars);
}

JNIEXPORT void JNICALL JNI_FN(sessionKeyboardSetText)(JNIEnv *env, jobject thiz, jlong handle, jstring text)
{
	(void)thiz;
	const char *chars = (*env)->GetStringUTFChars(env, text, NULL);
	chiaki_session_keyboard_set_text(&SESSION(handle)->session, chars);
	(*env)->ReleaseStringUTFChars(env, text, chars);
}

JNIEXPORT void JNICALL JNI_FN(sessionKeyboardAccept)(JNIEnv *env, jobject thiz, jlong handle)
{
	(void)env; (void)thiz;
	chiaki_session_keyboard_accept(&SESSION(handle)->session);
}

JNIEXPORT void JNICALL JNI_FN(sessionKeyboardReject)(JNIEnv *env, jobject thiz, jlong handle)
{
	(void)env; (void)thiz;
	chiaki_session_keyboard_reject(&SESSION(handle)->session);
}

JNIEXPORT void JNICALL JNI_FN(sessionGoHome)(JNIEnv *env, jobject thiz, jlong handle)
{
	(void)env; (void)thiz;
	chiaki_session_go_home(&SESSION(handle)->session);
}

JNIEXPORT void JNICALL JNI_FN(sessionGotoBed)(JNIEnv *env, jobject thiz, jlong handle)
{
	(void)env; (void)thiz;
	chiaki_session_goto_bed(&SESSION(handle)->session);
}
