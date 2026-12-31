//! The functions of `NativeSpeech.kt`.
//!
//! A handle is a pointer to a `Speaker`, which doesn't change.

use std::path::Path;

use jni::JNIEnv;
use jni::objects::{JClass, JObject, JString, JValue};
use jni::sys::{jfloat, jint, jlong};
use sapere_speech::Speaker;

type Failure = Box<dyn std::error::Error>;

/// Throws an `IOException` in Kotlin if `action` fails.
fn throwing<T>(
    env: &mut JNIEnv,
    fallback: T,
    action: impl FnOnce(&mut JNIEnv) -> Result<T, Failure>,
) -> T {
    action(env).unwrap_or_else(|error| {
        // A Java exception that is already pending stays as it is
        if !env.exception_check().unwrap_or(true) {
            let _ = env.throw_new("java/io/IOException", error.to_string());
        }
        fallback
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_cpsaul_noticias_learning_audio_NativeSpeech_open(
    mut env: JNIEnv,
    _: JClass,
    path: JString,
) -> jlong {
    throwing(&mut env, 0, |env| {
        let path: String = env.get_string(&path)?.into();
        Ok(Box::into_raw(Box::new(Speaker::open(Path::new(&path))?)) as jlong)
    })
}

/// # Safety
///
/// `handle` must come from `open`, and nothing can be using it.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_cpsaul_noticias_learning_audio_NativeSpeech_close(
    _: JNIEnv,
    _: JClass,
    handle: jlong,
) {
    // SAFETY: guaranteed by the caller
    drop(unsafe { Box::from_raw(handle as *mut Speaker) });
}

/// # Safety
///
/// `handle` must come from `open` and not have been closed.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_cpsaul_noticias_learning_audio_NativeSpeech_sampleRate(
    _: JNIEnv,
    _: JClass,
    handle: jlong,
) -> jint {
    // SAFETY: guaranteed by the caller
    let speaker = unsafe { &*(handle as *const Speaker) };
    speaker.sample_rate().cast_signed()
}

/// Gives each part of the sound to `sink`, until it answers false.
///
/// # Safety
///
/// `handle` must come from `open` and not have been closed.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_cpsaul_noticias_learning_audio_NativeSpeech_speak(
    mut env: JNIEnv,
    _: JClass,
    handle: jlong,
    text: JString,
    language: JString,
    voice: JString,
    volume: jfloat,
    sink: JObject,
) {
    throwing(&mut env, (), |env| {
        // SAFETY: guaranteed by the caller
        let speaker = unsafe { &*(handle as *const Speaker) };
        let text: String = env.get_string(&text)?.into();
        let language: String = env.get_string(&language)?.into();
        let voice: String = env.get_string(&voice)?.into();
        let mut failure = None;
        speaker.speak(&text, &language, &voice, volume, &mut |sound| {
            give(env, &sink, sound).unwrap_or_else(|error| {
                failure = Some(error);
                false
            })
        })?;
        failure.map_or(Ok(()), |error| Err(error.into()))
    });
}

fn give(env: &mut JNIEnv, sink: &JObject, sound: &[i16]) -> jni::errors::Result<bool> {
    // There can be many, and they're only released at the end of the function
    env.with_local_frame(4, |env| {
        let array = env.new_short_array(sound.len() as jint)?;
        env.set_short_array_region(&array, 0, sound)?;
        let answer = env.call_method(sink, "add", "([S)Z", &[JValue::Object(&array)])?;
        answer.z()
    })
}
