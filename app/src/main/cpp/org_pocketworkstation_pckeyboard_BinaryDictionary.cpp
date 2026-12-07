/*
** Copyright 2009, The Android Open Source Project
**
** Licensed under the Apache License, Version 2.0 (the "License");
** you may not use this file except in compliance with the License.
** You may obtain a copy of the License at
**
**     http://www.apache.org/licenses/LICENSE-2.0
**
** Unless required by applicable law or agreed to in writing, software
** distributed under the License is distributed on an "AS IS" BASIS,
** WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
** See the License for the specific language governing permissions and
** limitations under the License.
*/

#include <stdio.h>
#include <assert.h>
#include <exception>
#include <jni.h>
#include "dictionary.h"

using namespace latinime;

static bool hasCapacity(JNIEnv *env, jarray array, jlong required)
{
    if (env->ExceptionCheck() || !array || required < 0) return false;
    jsize capacity = env->GetArrayLength(array);
    return !env->ExceptionCheck() && required <= capacity;
}

static bool validQuery(JNIEnv *env, jintArray input, jint inputSize, jcharArray output,
        jintArray frequencies, jint wordLength, jint words, jint alternatives)
{
    return inputSize > 0 && inputSize < Dictionary::MAX_WORD_LENGTH
            && wordLength >= 2 && wordLength <= Dictionary::MAX_WORD_LENGTH
            && words > 0 && alternatives > 0
            && hasCapacity(env, input, (jlong) inputSize * alternatives)
            && hasCapacity(env, output, (jlong) wordLength * words)
            && hasCapacity(env, frequencies, words);
}

static jlong latinime_BinaryDictionary_open
        (JNIEnv *env, jobject object, jobject dictDirectBuffer,
         jint typedLetterMultiplier, jint fullWordMultiplier, jint size)
{
    if (env->ExceptionCheck() || !dictDirectBuffer || size <= 0
            || size > Dictionary::MAX_DICTIONARY_SIZE || typedLetterMultiplier <= 0
            || fullWordMultiplier <= 0) return 0;
    jlong capacity = env->GetDirectBufferCapacity(dictDirectBuffer);
    if (env->ExceptionCheck() || capacity < size) return 0;
    void *dict = env->GetDirectBufferAddress(dictDirectBuffer);
    if (env->ExceptionCheck() || !dict) return 0;
    try {
        Dictionary *dictionary = new Dictionary(dict, typedLetterMultiplier,
                fullWordMultiplier, size);
        if (!dictionary->isValid()) {
            delete dictionary;
            return 0;
        }
        return (jlong) dictionary;
    } catch (const std::exception &) {
        return 0;
    }
}

static int latinime_BinaryDictionary_getSuggestions(
        JNIEnv *env, jobject object, jlong dict, jintArray inputArray, jint arraySize,
        jcharArray outputArray, jintArray frequencyArray, jint maxWordLength, jint maxWords,
        jint maxAlternatives, jint skipPos, jintArray nextLettersArray, jint nextLettersSize)
{
    Dictionary *dictionary = (Dictionary*) dict;
    if (!dictionary || !validQuery(env, inputArray, arraySize, outputArray, frequencyArray,
            maxWordLength, maxWords, maxAlternatives) || skipPos < -1 || skipPos >= arraySize
            || nextLettersSize < 0 || (nextLettersSize > 0 && !nextLettersArray)
            || (nextLettersArray && !hasCapacity(env, nextLettersArray, nextLettersSize))) return 0;
    int *frequencies = NULL;
    int *inputCodes = NULL;
    jchar *outputChars = NULL;
    int *nextLetters = NULL;
    int count = 0;
    frequencies = env->GetIntArrayElements(frequencyArray, NULL);
    if (!frequencies || env->ExceptionCheck()) goto cleanup;
    inputCodes = env->GetIntArrayElements(inputArray, NULL);
    if (!inputCodes || env->ExceptionCheck()) goto cleanup;
    outputChars = env->GetCharArrayElements(outputArray, NULL);
    if (!outputChars || env->ExceptionCheck()) goto cleanup;
    if (nextLettersArray && nextLettersSize > 0) {
        nextLetters = env->GetIntArrayElements(nextLettersArray, NULL);
        if (!nextLetters || env->ExceptionCheck()) goto cleanup;
    }
    count = dictionary->getSuggestions(inputCodes, arraySize, (unsigned short*) outputChars,
            frequencies, maxWordLength, maxWords, maxAlternatives, skipPos, nextLetters,
            nextLettersSize);
cleanup:
    if (frequencies) env->ReleaseIntArrayElements(frequencyArray, frequencies, 0);
    if (inputCodes) env->ReleaseIntArrayElements(inputArray, inputCodes, JNI_ABORT);
    if (outputChars) env->ReleaseCharArrayElements(outputArray, outputChars, 0);
    if (nextLetters) env->ReleaseIntArrayElements(nextLettersArray, nextLetters, 0);
    return count;
}

static int latinime_BinaryDictionary_getBigrams
        (JNIEnv *env, jobject object, jlong dict, jcharArray prevWordArray, jint prevWordLength,
         jintArray inputArray, jint inputArraySize, jcharArray outputArray,
         jintArray frequencyArray, jint maxWordLength, jint maxBigrams, jint maxAlternatives)
{
    Dictionary *dictionary = (Dictionary*) dict;
    if (!dictionary || prevWordLength <= 0 || prevWordLength >= Dictionary::MAX_WORD_LENGTH
            || !hasCapacity(env, prevWordArray, prevWordLength)
            || !validQuery(env, inputArray, inputArraySize, outputArray, frequencyArray,
                    maxWordLength, maxBigrams, maxAlternatives)) return 0;
    jchar *prevWord = NULL;
    int *inputCodes = NULL;
    jchar *outputChars = NULL;
    int *frequencies = NULL;
    int count = 0;
    prevWord = env->GetCharArrayElements(prevWordArray, NULL);
    if (!prevWord || env->ExceptionCheck()) goto cleanup;
    inputCodes = env->GetIntArrayElements(inputArray, NULL);
    if (!inputCodes || env->ExceptionCheck()) goto cleanup;
    outputChars = env->GetCharArrayElements(outputArray, NULL);
    if (!outputChars || env->ExceptionCheck()) goto cleanup;
    frequencies = env->GetIntArrayElements(frequencyArray, NULL);
    if (!frequencies || env->ExceptionCheck()) goto cleanup;
    count = dictionary->getBigrams((unsigned short*) prevWord, prevWordLength, inputCodes,
            inputArraySize, (unsigned short*) outputChars, frequencies, maxWordLength,
            maxBigrams, maxAlternatives);
cleanup:
    if (prevWord) env->ReleaseCharArrayElements(prevWordArray, prevWord, JNI_ABORT);
    if (inputCodes) env->ReleaseIntArrayElements(inputArray, inputCodes, JNI_ABORT);
    if (outputChars) env->ReleaseCharArrayElements(outputArray, outputChars, 0);
    if (frequencies) env->ReleaseIntArrayElements(frequencyArray, frequencies, 0);
    return count;
}

static jboolean latinime_BinaryDictionary_isValidWord
        (JNIEnv *env, jobject object, jlong dict, jcharArray wordArray, jint wordLength)
{
    Dictionary *dictionary = (Dictionary*) dict;
    if (!dictionary || wordLength <= 0 || wordLength >= Dictionary::MAX_WORD_LENGTH
            || !hasCapacity(env, wordArray, wordLength)) return JNI_FALSE;
    jchar *word = env->GetCharArrayElements(wordArray, NULL);
    if (!word) return JNI_FALSE;
    jboolean result = !env->ExceptionCheck()
            && dictionary->isValidWord((unsigned short*) word, wordLength);
    env->ReleaseCharArrayElements(wordArray, word, JNI_ABORT);
    return result;
}

static void latinime_BinaryDictionary_close(JNIEnv *env, jobject object, jlong dict)
{
    delete (Dictionary*) dict;
}

static JNINativeMethod gMethods[] = {
    {"openNative", "(Ljava/nio/ByteBuffer;III)J", (void*)latinime_BinaryDictionary_open},
    {"closeNative", "(J)V", (void*)latinime_BinaryDictionary_close},
    {"getSuggestionsNative", "(J[II[C[IIIII[II)I", (void*)latinime_BinaryDictionary_getSuggestions},
    {"isValidWordNative", "(J[CI)Z", (void*)latinime_BinaryDictionary_isValidWord},
    {"getBigramsNative", "(J[CI[II[C[IIII)I", (void*)latinime_BinaryDictionary_getBigrams}
};

static int registerNatives(JNIEnv *env)
{
    jclass clazz = env->FindClass("org/pocketworkstation/pckeyboard/BinaryDictionary");
    if (!clazz) return JNI_FALSE;
    int result = env->RegisterNatives(clazz, gMethods, sizeof(gMethods) / sizeof(gMethods[0]));
    env->DeleteLocalRef(clazz);
    return result < 0 ? JNI_FALSE : JNI_TRUE;
}

jint JNI_OnLoad(JavaVM* vm, void* reserved)
{
    JNIEnv* env = NULL;
    if (vm->GetEnv((void**) &env, JNI_VERSION_1_4) != JNI_OK || !env) return -1;
    return registerNatives(env) ? JNI_VERSION_1_4 : -1;
}
