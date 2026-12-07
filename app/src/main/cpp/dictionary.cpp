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

#include <string.h>
#include <algorithm>
#include <limits.h>

#include "dictionary.h"
#include "basechars.h"
#include "char_utils.h"

#define DICTIONARY_VERSION_MIN 200
#define DICTIONARY_HEADER_SIZE 2
#define NOT_VALID_WORD -99

namespace latinime {

static int multiplyFrequency(int value, int multiplier)
{
    if (value <= 0 || multiplier <= 0) return 0;
    return value > INT_MAX / multiplier ? INT_MAX : value * multiplier;
}

Dictionary::Dictionary(void *dict, int typedLetterMultiplier, int fullWordMultiplier, int size)
{
    mDict = (unsigned char*) dict;
    mTypedLetterMultiplier = typedLetterMultiplier;
    mFullWordMultiplier = fullWordMultiplier;
    mDictSize = size;
    mAsset = NULL;
    mVersion = contains(0, 1) ? mDict[0] : 0;
    mBigram = contains(1, 1) ? mDict[1] : 0;
    mValid = validateStructure();
}

Dictionary::~Dictionary()
{
}

bool
Dictionary::contains(int pos, int length) const
{
    return mDict && pos >= 0 && length >= 0 && pos <= mDictSize
            && length <= mDictSize - pos;
}

bool
Dictionary::checkIfDictVersionIsLatest()
{
    return mDictSize >= DICTIONARY_HEADER_SIZE && mVersion >= DICTIONARY_VERSION_MIN
            && (mBigram == 0 || mBigram == 1);
}

bool
Dictionary::decodeNode(int pos, Node *node) const
{
    if (!contains(pos, 1)) return false;
    node->character = mDict[pos++];
    if (node->character == 0xFF) {
        if (!contains(pos, 2)) return false;
        node->character = (mDict[pos] << 8) | mDict[pos + 1];
        pos += 2;
    }
    if (!node->character || !contains(pos, 1)) return false;
    int flags = mDict[pos];
    node->terminal = (flags & FLAG_TERMINAL_MASK) != 0;
    node->child = 0;
    if (flags & FLAG_ADDRESS_MASK) {
        if (!contains(pos, 3)) return false;
        node->child = ((flags & 0x3F) << 16) | (mDict[pos + 1] << 8) | mDict[pos + 2];
        if (node->child == 0 || !contains(node->child, 1)) return false;
        pos += 3;
    } else {
        ++pos;
    }
    node->frequency = 1;
    node->bigram = -1;
    if (node->terminal) {
        if (!contains(pos, 1)) return false;
        node->frequency = mDict[pos++];
        if (mDictSize >= DICTIONARY_HEADER_SIZE && mVersion >= DICTIONARY_VERSION_MIN
                && (mBigram == 0 || mBigram == 1)) {
            if (!contains(pos, 1)) return false;
            node->bigram = pos;
            if (mDict[pos] & FLAG_BIGRAM_READ) {
                bool continued;
                do {
                    if (!contains(pos, 4)) return false;
                    int address = ((mDict[pos] & 0x3F) << 16)
                            | (mDict[pos + 1] << 8) | mDict[pos + 2];
                    if (!contains(address, 1)) return false;
                    continued = (mDict[pos + 3] & FLAG_BIGRAM_CONTINUED) != 0;
                    pos += 4;
                } while (continued);
            } else {
                ++pos;
            }
        }
    }
    node->end = pos;
    return true;
}

const Dictionary::NodeIndex *
Dictionary::findNode(int address) const
{
    NodeIndex key = { address, -1, false };
    std::vector<NodeIndex>::const_iterator found =
            std::lower_bound(mNodes.begin(), mNodes.end(), key);
    return found != mNodes.end() && found->address == address ? &*found : NULL;
}

bool
Dictionary::validateStructure()
{
    if (!contains(0, 1) || mDictSize > MAX_DICTIONARY_SIZE) return false;
    struct Branch { int address; int parent; int depth; };
    int root = checkIfDictVersionIsLatest() ? DICTIONARY_HEADER_SIZE : 0;
    std::vector<unsigned char> used(mDictSize, 0);
    for (int i = 0; i < root; ++i) used[i] = 1;
    std::vector<Branch> pending;
    Branch first = { root, -1, 0 };
    pending.push_back(first);
    while (!pending.empty()) {
        Branch branch = pending.back();
        pending.pop_back();
        int pos = branch.address;
        if (branch.depth >= 1024 || !contains(pos, 1) || used[pos]) return false;
        used[pos] = 1;
        int count = mDict[pos++];
        for (int i = 0; i < count; ++i) {
            int start = pos;
            Node node;
            if (!decodeNode(pos, &node)) return false;
            for (; pos < node.end; ++pos) {
                if (used[pos]) return false;
                used[pos] = 1;
            }
            NodeIndex entry = { start, branch.parent, node.terminal };
            mNodes.push_back(entry);
            if (node.child) {
                Branch child = { node.child, start, branch.depth + 1 };
                pending.push_back(child);
            }
        }
    }
    std::sort(mNodes.begin(), mNodes.end());
    for (size_t i = 0; i < mNodes.size(); ++i) {
        Node node;
        if (!decodeNode(mNodes[i].address, &node)) return false;
        int pos = node.bigram;
        if (pos < 0 || !(mDict[pos] & FLAG_BIGRAM_READ)) continue;
        bool continued;
        do {
            int address = ((mDict[pos] & 0x3F) << 16)
                    | (mDict[pos + 1] << 8) | mDict[pos + 2];
            const NodeIndex *target = findNode(address);
            if (!target || !target->terminal) {
                return false;
            }
            continued = (mDict[pos + 3] & FLAG_BIGRAM_CONTINUED) != 0;
            pos += 4;
        } while (continued);
    }
    return true;
}

int Dictionary::getSuggestions(int *codes, int codesSize, unsigned short *outWords, int *frequencies,
        int maxWordLength, int maxWords, int maxAlternatives, int skipPos,
        int *nextLetters, int nextLettersSize)
{
    if (!mValid || !codes || !outWords || !frequencies || codesSize <= 0
            || codesSize >= MAX_WORD_LENGTH || maxWordLength < 2
            || maxWordLength > MAX_WORD_LENGTH || maxWords <= 0 || maxAlternatives <= 0
            || codesSize > INT_MAX / maxAlternatives || maxWords > INT_MAX / maxWordLength
            || skipPos < -1 || skipPos >= codesSize || nextLettersSize < 0
            || (nextLettersSize > 0 && !nextLetters)) return 0;
    mFrequencies = frequencies;
    mOutputChars = outWords;
    mInputCodes = codes;
    mInputLength = codesSize;
    mMaxAlternatives = maxAlternatives;
    mMaxWordLength = maxWordLength;
    mMaxWords = maxWords;
    mSkipPos = skipPos;
    mMaxEditDistance = mInputLength < 5 ? 2 : mInputLength / 2;
    mNextLettersFrequencies = nextLetters;
    mNextLettersSize = nextLettersSize;
    int root = checkIfDictVersionIsLatest() ? DICTIONARY_HEADER_SIZE : 0;
    getWordsRec(root, 0, mInputLength * 3, false, 1, 0, 0);
    int count = 0;
    while (count < mMaxWords && mFrequencies[count] > 0) ++count;
    return count;
}

void
Dictionary::registerNextLetter(unsigned short c)
{
    if (mNextLettersFrequencies && c < mNextLettersSize
            && mNextLettersFrequencies[c] < INT_MAX) {
        mNextLettersFrequencies[c]++;
    }
}

int
Dictionary::wideStrLen(unsigned short *str)
{
    if (!str) return 0;
    unsigned short *end = str;
    while (end - str < mMaxWordLength && *end) ++end;
    return end - str;
}

bool
Dictionary::addWord(unsigned short *word, int length, int frequency)
{
    if (length <= 0 || length >= mMaxWordLength || length >= MAX_WORD_LENGTH) return false;
    word[length] = 0;
    int insertAt = 0;
    while (insertAt < mMaxWords) {
        if (frequency > mFrequencies[insertAt]
                || (mFrequencies[insertAt] == frequency
                    && length < wideStrLen(mOutputChars + insertAt * mMaxWordLength))) break;
        ++insertAt;
    }
    if (insertAt >= mMaxWords) return false;
    memmove(mFrequencies + insertAt + 1, mFrequencies + insertAt,
            (mMaxWords - insertAt - 1) * sizeof(mFrequencies[0]));
    mFrequencies[insertAt] = frequency;
    memmove(mOutputChars + (insertAt + 1) * mMaxWordLength,
            mOutputChars + insertAt * mMaxWordLength,
            (mMaxWords - insertAt - 1) * sizeof(short) * mMaxWordLength);
    unsigned short *dest = mOutputChars + insertAt * mMaxWordLength;
    memcpy(dest, word, length * sizeof(*word));
    dest[length] = 0;
    return true;
}

bool
Dictionary::addWordBigram(unsigned short *word, int length, int frequency)
{
    if (length <= 0 || length >= mMaxWordLength || length >= MAX_WORD_LENGTH) return false;
    word[length] = 0;
    int insertAt = 0;
    while (insertAt < mMaxBigrams) {
        if (frequency > mBigramFreq[insertAt]
                || (mBigramFreq[insertAt] == frequency
                    && length < wideStrLen(mBigramChars + insertAt * mMaxWordLength))) break;
        ++insertAt;
    }
    if (insertAt >= mMaxBigrams) return false;
    memmove(mBigramFreq + insertAt + 1, mBigramFreq + insertAt,
            (mMaxBigrams - insertAt - 1) * sizeof(mBigramFreq[0]));
    mBigramFreq[insertAt] = frequency;
    memmove(mBigramChars + (insertAt + 1) * mMaxWordLength,
            mBigramChars + insertAt * mMaxWordLength,
            (mMaxBigrams - insertAt - 1) * sizeof(short) * mMaxWordLength);
    unsigned short *dest = mBigramChars + insertAt * mMaxWordLength;
    memcpy(dest, word, length * sizeof(*word));
    dest[length] = 0;
    return true;
}

unsigned short
Dictionary::toLowerCase(unsigned short c)
{
    if (c < sizeof(BASE_CHARS) / sizeof(BASE_CHARS[0])) c = BASE_CHARS[c];
    if (c >= 'A' && c <= 'Z') {
        c |= 32;
    } else if (c > 127) {
        c = latin_tolower(c);
    }
    return c;
}

bool
Dictionary::sameAsTyped(unsigned short *word, int length)
{
    if (length != mInputLength) return false;
    int *inputCodes = mInputCodes;
    while (length--) {
        if ((unsigned int) *inputCodes != (unsigned int) *word) return false;
        inputCodes += mMaxAlternatives;
        ++word;
    }
    return true;
}

static char QUOTE = '\'';

void
Dictionary::getWordsRec(int pos, int depth, int maxDepth, bool completion, int snr, int inputIndex,
        int diffs)
{
    if (depth > maxDepth || depth >= mMaxWordLength - 1
            || depth >= MAX_WORD_LENGTH - 1 || !contains(pos, 1)) return;
    if (diffs > mMaxEditDistance) return;
    int count = mDict[pos++];
    int *currentChars = NULL;
    if (mInputLength <= inputIndex) {
        completion = true;
    } else {
        currentChars = mInputCodes + inputIndex * mMaxAlternatives;
    }
    for (int i = 0; i < count; ++i) {
        Node node;
        if (!decodeNode(pos, &node)) return;
        pos = node.end;
        unsigned short c = node.character;
        unsigned short lowerC = toLowerCase(c);
        bool terminal = node.terminal;
        int childrenAddress = node.child;
        int freq = node.frequency;
        if (completion) {
            mWord[depth] = c;
            if (terminal) {
                addWord(mWord, depth + 1, multiplyFrequency(freq, snr));
                if (depth >= mInputLength && mSkipPos < 0) {
                    registerNextLetter(mWord[mInputLength]);
                }
            }
            if (childrenAddress != 0) {
                getWordsRec(childrenAddress, depth + 1, maxDepth,
                        completion, snr, inputIndex, diffs);
            }
        } else if ((c == QUOTE && currentChars[0] != QUOTE) || mSkipPos == depth) {
            mWord[depth] = c;
            if (childrenAddress != 0) {
                getWordsRec(childrenAddress, depth + 1, maxDepth, false, snr, inputIndex, diffs);
            }
        } else {
            int j = 0;
            while (j < mMaxAlternatives && currentChars[j] > 0) {
                if (currentChars[j] == lowerC || currentChars[j] == c) {
                    int addedWeight = j == 0 ? mTypedLetterMultiplier : 1;
                    mWord[depth] = c;
                    if (mInputLength == inputIndex + 1) {
                        if (terminal && !sameAsTyped(mWord, depth + 1)) {
                            int finalFreq = multiplyFrequency(multiplyFrequency(freq, snr),
                                    addedWeight);
                            if (mSkipPos < 0) {
                                finalFreq = multiplyFrequency(finalFreq, mFullWordMultiplier);
                            }
                            addWord(mWord, depth + 1, finalFreq);
                        }
                        if (childrenAddress != 0) {
                            getWordsRec(childrenAddress, depth + 1, maxDepth, true,
                                    multiplyFrequency(snr, addedWeight), inputIndex + 1,
                                    diffs + (j > 0));
                        }
                    } else if (childrenAddress != 0) {
                        getWordsRec(childrenAddress, depth + 1, maxDepth, false,
                                multiplyFrequency(snr, addedWeight), inputIndex + 1,
                                diffs + (j > 0));
                    }
                }
                ++j;
                if (mSkipPos >= 0) break;
            }
        }
    }
}

int
Dictionary::getBigrams(unsigned short *prevWord, int prevWordLength, int *codes, int codesSize,
        unsigned short *bigramChars, int *bigramFreq, int maxWordLength, int maxBigrams,
        int maxAlternatives)
{
    if (!mValid || !prevWord || prevWordLength <= 0 || prevWordLength >= MAX_WORD_LENGTH
            || !codes || codesSize <= 0 || codesSize >= MAX_WORD_LENGTH || !bigramChars
            || !bigramFreq || maxWordLength < 2 || maxWordLength > MAX_WORD_LENGTH
            || maxBigrams <= 0 || maxAlternatives <= 0
            || codesSize > INT_MAX / maxAlternatives || maxBigrams > INT_MAX / maxWordLength
            || mBigram != 1 || !checkIfDictVersionIsLatest()) return 0;
    mBigramFreq = bigramFreq;
    mBigramChars = bigramChars;
    mInputCodes = codes;
    mInputLength = codesSize;
    mMaxWordLength = maxWordLength;
    mMaxBigrams = maxBigrams;
    mMaxAlternatives = maxAlternatives;
    int pos = isValidWordRec(DICTIONARY_HEADER_SIZE, prevWord, 0, prevWordLength);
    if (!contains(pos, 1) || !(mDict[pos] & FLAG_BIGRAM_READ)) return 0;
    bool continued;
    int visited = 0;
    do {
        if (!contains(pos, 4)) return 0;
        int address = ((mDict[pos] & 0x3F) << 16) | (mDict[pos + 1] << 8) | mDict[pos + 2];
        searchForTerminalNode(address, mDict[pos + 3] & FLAG_BIGRAM_FREQ);
        continued = (mDict[pos + 3] & FLAG_BIGRAM_CONTINUED) != 0;
        pos += 4;
    } while (continued && ++visited < maxBigrams);
    int count = 0;
    while (count < maxBigrams && mBigramFreq[count] > 0) ++count;
    return count;
}

bool
Dictionary::searchForTerminalNode(int address, int frequency)
{
    unsigned short word[MAX_WORD_LENGTH];
    int length = 0;
    while (address >= 0) {
        if (length >= mMaxWordLength - 1 || length >= MAX_WORD_LENGTH - 1) return false;
        const NodeIndex *entry = findNode(address);
        Node node;
        if (!entry || !decodeNode(address, &node) || (length == 0 && !node.terminal)) {
            return false;
        }
        word[length++] = node.character;
        if (entry->parent == address) return false;
        address = entry->parent;
    }
    if (length == 0) return false;
    std::reverse(word, word + length);
    word[length] = 0;
    return checkFirstCharacter(word) && addWordBigram(word, length, frequency);
}

bool
Dictionary::checkFirstCharacter(unsigned short *word)
{
    for (int i = 0; i < mMaxAlternatives; ++i) {
        if ((unsigned int) mInputCodes[i] == (unsigned int) *word) return true;
    }
    return false;
}

bool
Dictionary::isValidWord(unsigned short *word, int length)
{
    if (!mValid || !word || length <= 0 || length >= MAX_WORD_LENGTH) return false;
    int root = checkIfDictVersionIsLatest() ? DICTIONARY_HEADER_SIZE : 0;
    return isValidWordRec(root, word, 0, length) != NOT_VALID_WORD;
}

int
Dictionary::isValidWordRec(int pos, unsigned short *word, int offset, int length)
{
    if (offset < 0 || offset >= length || offset >= MAX_WORD_LENGTH - 1
            || !contains(pos, 1)) return NOT_VALID_WORD;
    int count = mDict[pos++];
    for (int i = 0; i < count; ++i) {
        Node node;
        if (!decodeNode(pos, &node)) return NOT_VALID_WORD;
        pos = node.end;
        if (node.character != word[offset]) continue;
        if (offset == length - 1) {
            if (node.terminal) return node.bigram >= 0 ? node.bigram : node.end;
        } else if (node.child) {
            int result = isValidWordRec(node.child, word, offset + 1, length);
            if (result != NOT_VALID_WORD) return result;
        }
    }
    return NOT_VALID_WORD;
}

} // namespace latinime
