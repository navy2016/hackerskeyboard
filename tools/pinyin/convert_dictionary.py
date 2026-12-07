#!/usr/bin/env python3
import argparse
import gzip
import hashlib
import io
from pathlib import Path
import re
from decimal import Decimal, InvalidOperation

SOURCE_URL = "https://raw.githubusercontent.com/oxangen/PinyinIME/master/jni/data/rawdict_utf16_65105_freq.txt"
SOURCE_BLOB_SHA1 = "28805ba68eb8df265c1d227fb99e841ff3302aef"
SOURCE_SHA256 = "408700f28a56091fa07f3b849a0f134fbfc71e6b2ae9b3f52973a5b076f599ff"


def convert(source):
    blob = hashlib.sha1(b"blob " + str(len(source)).encode("ascii") + b"\0" + source).hexdigest()
    if blob != SOURCE_BLOB_SHA1 or hashlib.sha256(source).hexdigest() != SOURCE_SHA256:
        raise ValueError("Source does not match the reviewed AOSP dictionary")
    entries = {}
    source_rows = 0
    simplified_rows = 0
    for number, line in enumerate(source.decode("utf-16").splitlines(), 1):
        fields = line.split()
        if len(fields) < 4 or fields[2] not in {"0", "1"}:
            raise ValueError(f"Invalid source row {number}")
        word, frequency, simplified, *syllables = fields
        source_rows += 1
        try:
            value = Decimal(frequency)
        except InvalidOperation as error:
            raise ValueError(f"Invalid frequency on row {number}") from error
        if not value.is_finite() or not 0 < value <= Decimal("1e12"):
            raise ValueError(f"Out-of-range frequency on row {number}")
        if not 1 <= len(word) <= 32 or any(ch.isspace() or ord(ch) < 32 for ch in word):
            raise ValueError(f"Invalid word on row {number}")
        syllables = [s.lower().replace("ü", "v") for s in syllables]
        if any(not re.fullmatch("[a-z]{1,6}", s) for s in syllables):
            raise ValueError(f"Invalid syllables on row {number}")
        spelling = "'".join(syllables)
        if len(spelling) > 64:
            raise ValueError(f"Spelling too long on row {number}")
        if simplified != "0":
            continue
        simplified_rows += 1
        key = (spelling, word)
        entries[key] = max(entries.get(key, Decimal(0)), value)
    if not entries or len(entries) > 100000:
        raise ValueError("Invalid dictionary entry count")
    lines = [f"{spelling}\t{word}\t{format(value, 'f')}\n"
             for (spelling, word), value in sorted(entries.items())]
    if any(len(line) > 513 for line in lines):
        raise ValueError("Dictionary row exceeds the loader limit")
    payload = "".join(lines).encode("utf-8")
    if len(payload) > 16 * 1024 * 1024:
        raise ValueError("Dictionary exceeds the loader limit")
    output = io.BytesIO()
    with gzip.GzipFile(filename="", mode="wb", fileobj=output, compresslevel=9, mtime=0) as stream:
        stream.write(payload)
    return output.getvalue(), payload, source_rows, simplified_rows, len(entries)


def main():
    parser = argparse.ArgumentParser(description="Convert the pinned AOSP UTF-16 dictionary offline")
    parser.add_argument("source", type=Path, help=f"Local copy of {SOURCE_URL}")
    parser.add_argument("output", type=Path, help="dictionary.pydict output path (gzip bytes; avoid AAPT .gz conversion)")
    parser.add_argument("--check", action="store_true", help="Verify output without modifying it")
    args = parser.parse_args()
    compressed, payload, rows, simplified, entries = convert(args.source.read_bytes())
    if args.check:
        if args.output.read_bytes() != compressed:
            raise SystemExit("Dictionary output is not reproducible from the pinned source")
    else:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_bytes(compressed)
    print(f"source_rows={rows} simplified_rows={simplified} entries={entries}")
    print(f"uncompressed_bytes={len(payload)} gzip_bytes={len(compressed)}")
    print(f"tsv_sha256={hashlib.sha256(payload).hexdigest()}")
    print(f"gzip_sha256={hashlib.sha256(compressed).hexdigest()}")


if __name__ == "__main__":
    main()
