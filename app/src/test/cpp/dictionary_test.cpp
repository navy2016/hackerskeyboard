#include <assert.h>
#include <limits.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <vector>

#include "dictionary.h"

using latinime::Dictionary;
typedef std::vector<unsigned char> Bytes;

static void setAddress(Bytes &bytes, int pos, int address, int flags)
{
    bytes[pos] = flags | ((address >> 16) & 0x3F);
    bytes[pos + 1] = (address >> 8) & 0xFF;
    bytes[pos + 2] = address & 0xFF;
}

static void addCharacter(Bytes &bytes, unsigned short character)
{
    if (character >= 255) {
        bytes.push_back(255);
        bytes.push_back(character >> 8);
    }
    bytes.push_back(character & 255);
}

static Bytes chain(int length, bool modern, bool bigram = false,
        unsigned short character = 'a')
{
    Bytes bytes;
    if (modern) {
        bytes.push_back(200);
        bytes.push_back(bigram ? 1 : 0);
    }
    bytes.push_back(bigram ? 2 : 1);
    if (bigram) {
        bytes.push_back('p');
        bytes.push_back(0x80);
        bytes.push_back(100);
        bytes.push_back(0x80);
        bytes.push_back(0);
        bytes.push_back(0);
        bytes.push_back(70);
    }
    for (int i = 0; i < length; ++i) {
        int address = bytes.size();
        addCharacter(bytes, character);
        if (i == length - 1) {
            bytes.push_back(0x80);
            bytes.push_back(255);
            if (modern) bytes.push_back(0);
            if (bigram) setAddress(bytes, 6, address, 0x80);
        } else {
            int pos = bytes.size();
            bytes.resize(pos + 3);
            setAddress(bytes, pos, bytes.size(), 0x40);
            bytes.push_back(1);
        }
    }
    return bytes;
}

static bool valid(Bytes &bytes)
{
    Dictionary dictionary(bytes.empty() ? NULL : &bytes[0], 2, 2, bytes.size());
    return dictionary.isValid();
}

static void testFormatsAndTruncation()
{
    for (int modern = 0; modern < 2; ++modern) {
        Bytes bytes = chain(2, modern);
        Dictionary dictionary(&bytes[0], 2, 2, bytes.size());
        assert(dictionary.isValid());
        unsigned short word[] = { 'a', 'a' };
        assert(dictionary.isValidWord(word, 2));
        assert(!dictionary.isValidWord(word, 0));
        assert(!dictionary.isValidWord(word, -1));
        assert(!dictionary.isValidWord(NULL, 2));
        assert(!dictionary.isValidWord(word, 128));
        int input[] = { 'a' };
        unsigned short output[48] = {};
        int frequency = 0;
        assert(dictionary.getSuggestions(input, 1, output, &frequency,
                48, 1, 1, -1, NULL, 0) == 1);
        assert(output[0] == 'a' && output[1] == 'a' && output[2] == 0);
        assert(frequency == 510);
        for (size_t size = 0; size < bytes.size(); ++size) {
            Bytes truncated(bytes.begin(), bytes.begin() + size);
            assert(!valid(truncated));
        }
    }
    Bytes emptyOld(1, 0);
    assert(valid(emptyOld));
    Bytes emptyNew = { 200, 0, 0 };
    assert(valid(emptyNew));
    emptyNew[0] = 255;
    emptyNew[1] = 1;
    assert(valid(emptyNew));
    Bytes unicode = chain(1, true, false, 0x4E2D);
    assert(valid(unicode));
    Dictionary dictionary(&unicode[0], 2, 2, unicode.size());
    unsigned short word = 0x4E2D;
    assert(dictionary.isValidWord(&word, 1));
    for (size_t size = 0; size < unicode.size(); ++size) {
        Bytes truncated(unicode.begin(), unicode.begin() + size);
        assert(!valid(truncated));
    }
    Dictionary nullDictionary(NULL, 2, 2, 10);
    assert(!nullDictionary.isValid());
    Dictionary negativeSize(&unicode[0], 2, 2, -1);
    assert(!negativeSize.isValid());
    Dictionary oversized(&unicode[0], 2, 2, Dictionary::MAX_DICTIONARY_SIZE + 1);
    assert(!oversized.isValid());
}

static void testInvalidStructure()
{
    Bytes bad = { 1, 'a', 0x40 };
    assert(!valid(bad));
    bad = { 1, 'a', 0x40, 0 };
    assert(!valid(bad));
    bad = { 1, 'a', 0x40, 0, 0 };
    assert(!valid(bad));
    bad = { 1, 'a', 0x40, 0xFF, 0xFF };
    assert(!valid(bad));
    bad = { 200, 0, 1, 'a', 0x40, 0, 2 };
    assert(!valid(bad));
    bad = chain(3, false);
    setAddress(bad, 7, 5, 0x40);
    assert(!valid(bad));
    bad = chain(2, true);
    setAddress(bad, 4, 4, 0x40);
    assert(!valid(bad));
    bad = { 2, 'a', 0x40, 0, 9, 'b', 0x40, 0, 9, 1, 'c', 0x80, 10 };
    assert(!valid(bad));
    Bytes deep = chain(1024, false);
    assert(valid(deep));
    deep = chain(1025, false);
    assert(!valid(deep));
}

static void testLengthsAndSaturation()
{
    const int lengths[] = { 2, 40, 47, 48, 127, 128, 200 };
    for (int length : lengths) {
        Bytes bytes = chain(length, true);
        Dictionary dictionary(&bytes[0], 2, 2, bytes.size());
        assert(dictionary.isValid());
        for (int slot : { 48, 128 }) {
            int typed = length - 1;
            if (typed > slot - 1) typed = slot - 1;
            std::vector<int> input(typed, 'a');
            std::vector<unsigned short> output(slot + 2, 0);
            output.front() = 0xCAFE;
            output.back() = 0xBEEF;
            int frequency = 0;
            int next[256] = {};
            next['a'] = INT_MAX;
            int count = dictionary.getSuggestions(&input[0], typed, &output[1], &frequency,
                    slot, 1, 1, -1, next, 256);
            assert(output.front() == 0xCAFE && output.back() == 0xBEEF);
            assert(next['a'] == INT_MAX);
            assert(count == (length < slot ? 1 : 0));
            if (count) {
                assert(output[length + 1] == 0);
                if (length >= 40) assert(frequency == INT_MAX);
            }
        }
    }
    Bytes fullWord = chain(40, true, false, 'A');
    Dictionary fullWordDictionary(&fullWord[0], 2, INT_MAX, fullWord.size());
    int fullInput[40];
    for (int i = 0; i < 40; ++i) fullInput[i] = 'a';
    unsigned short fullOutput[48] = {};
    int fullFrequency = 0;
    assert(fullWordDictionary.getSuggestions(fullInput, 40, fullOutput, &fullFrequency,
            48, 1, 1, -1, NULL, 0) == 1);
    assert(fullFrequency == INT_MAX && fullOutput[40] == 0);
    Bytes bytes = chain(2, true);
    Dictionary dictionary(&bytes[0], INT_MAX, INT_MAX, bytes.size());
    int input[] = { 'a' };
    unsigned short output[48] = {};
    int frequency = 0;
    assert(dictionary.getSuggestions(input, 1, output, &frequency,
            48, 1, 1, -1, NULL, 0) == 1);
    assert(frequency == INT_MAX);
    assert(dictionary.getSuggestions(input, 128, output, &frequency,
            48, 1, 1, -1, NULL, 0) == 0);
    assert(dictionary.getSuggestions(input, 1, output, &frequency,
            1, 1, 1, -1, NULL, 0) == 0);
    assert(dictionary.getSuggestions(input, 1, output, &frequency,
            48, 1, 0, -1, NULL, 0) == 0);
    assert(dictionary.getSuggestions(input, 1, output, &frequency,
            48, 1, 1, -1, NULL, 1) == 0);
    assert(dictionary.getSuggestions(input, 1, output, &frequency,
            48, INT_MAX, 1, -1, NULL, 0) == 0);
}

static void testBigrams()
{
    for (int length : { 1, 2, 47, 48, 127, 128, 200 }) {
        Bytes bytes = chain(length, true, true, 0x4E2D);
        Dictionary dictionary(&bytes[0], 2, 2, bytes.size());
        assert(dictionary.isValid());
        unsigned short previous = 'p';
        int input = 0x4E2D;
        for (int slot : { 48, 128 }) {
            std::vector<unsigned short> output(slot + 2, 0);
            output.front() = 0xCAFE;
            output.back() = 0xBEEF;
            int frequency = 0;
            int count = dictionary.getBigrams(&previous, 1, &input, 1, &output[1],
                    &frequency, slot, 1, 1);
            assert(count == (length < slot ? 1 : 0));
            assert(output.front() == 0xCAFE && output.back() == 0xBEEF);
            if (count) {
                assert(output[1] == 0x4E2D && output[length + 1] == 0);
                assert(frequency == 70);
            }
        }
    }
    Bytes bytes = chain(2, true, true);
    for (size_t size = 0; size < bytes.size(); ++size) {
        Bytes truncated(bytes.begin(), bytes.begin() + size);
        assert(!valid(truncated));
    }
    for (int target : { 0, 2, 4, 6, 10, 0x3FFFFF }) {
        Bytes bad = bytes;
        setAddress(bad, 6, target, 0x80);
        assert(!valid(bad));
    }
    Bytes bad = chain(1, true, true);
    bad[9] |= 0x80;
    assert(!valid(bad));
    bad = chain(1, true, true);
    bad[11] = 0;
    assert(!valid(bad));
    Bytes continued = { 200, 1, 3, 'p', 0x80, 100,
        0x80, 0, 14, 0x80 | 60, 0, 0, 18, 70,
        'a', 0x80, 100, 0, 'b', 0x80, 100, 0 };
    assert(valid(continued));
    Dictionary dictionary(&continued[0], 2, 2, continued.size());
    unsigned short previous = 'p';
    int input[] = { 'a', 'b' };
    unsigned short output[96] = {};
    int frequencies[2] = {};
    assert(dictionary.getBigrams(&previous, 1, input, 1, output, frequencies,
            48, 2, 2) == 2);
    assert(output[0] == 'b' && output[48] == 'a');
    assert(frequencies[0] == 70 && frequencies[1] == 60);
    assert(dictionary.getBigrams(&previous, 0, input, 1, output, frequencies,
            48, 2, 2) == 0);
    int unrelated = 'x';
    memset(output, 0, sizeof(output));
    memset(frequencies, 0, sizeof(frequencies));
    assert(dictionary.getBigrams(&previous, 1, &unrelated, 1, output, frequencies,
            48, 2, 1) == 0);
}

static void testRandomBytes()
{
    uint32_t state = 0x12345678;
    for (int iteration = 0; iteration < 10000; ++iteration) {
        Bytes bytes(iteration % 128 + 1);
        for (size_t i = 0; i < bytes.size(); ++i) {
            state = state * 1664525U + 1013904223U;
            bytes[i] = state >> 24;
        }
        Dictionary dictionary(&bytes[0], 2, 2, bytes.size());
        int input = 'a';
        unsigned short previous = 'p';
        unsigned short output[48] = {};
        int frequency = 0;
        dictionary.getSuggestions(&input, 1, output, &frequency, 48, 1, 1, -1, NULL, 0);
        dictionary.getBigrams(&previous, 1, &input, 1, output, &frequency, 48, 1, 1);
        dictionary.isValidWord(&previous, 1);
    }
}

int main()
{
    testFormatsAndTruncation();
    testInvalidStructure();
    testLengthsAndSaturation();
    testBigrams();
    testRandomBytes();
    puts("dictionary regression tests passed");
    return 0;
}
