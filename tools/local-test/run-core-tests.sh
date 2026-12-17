#!/usr/bin/env bash
# Uji modul :core tanpa Gradle (untuk lingkungan tanpa akses Maven/Google).
# Butuh kotlinc di PATH atau variabel KOTLINC. Di mesin biasa cukup: ./gradlew :core:test
#
# Aturan skrip ini:
#  - Kegagalan kompilasi LANGSUNG menghentikan proses (kode keluar 1) dan galatnya ditampilkan penuh.
#  - Tidak ada perintah yang menelan kode keluar kompilator.
#  - Jumlah tes yang dilaporkan dihitung dari baris PASS/FAIL yang benar-benar dicetak runner, lalu
#    dicocokkan dengan jumlah anotasi @Test di sumber tes. Bila tidak sama, skrip gagal.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
KOTLINC="${KOTLINC:-kotlinc}"
OUT="$ROOT/tools/local-test/out"

if ! command -v "$KOTLINC" >/dev/null 2>&1; then
  echo "GAGAL: kotlinc tidak ditemukan. Tambahkan ke PATH atau set KOTLINC=/jalur/ke/kotlinc." >&2
  exit 2
fi
KOTLINC_PATH="$(readlink -f "$(command -v "$KOTLINC")")"
STDLIB="$(dirname "$KOTLINC_PATH")/../lib"
for j in kotlin-stdlib.jar kotlin-test.jar; do
  if [ ! -f "$STDLIB/$j" ]; then
    echo "GAGAL: $STDLIB/$j tidak ada. Pakai distribusi kotlinc lengkap." >&2
    exit 2
  fi
done

rm -rf "$OUT" && mkdir -p "$OUT/main" "$OUT/test"

# Jalankan kotlinc, simpan keluaran ke berkas, periksa kode keluarnya, baru tampilkan.
compile() {
  local label="$1"; shift
  local log="$OUT/$label.log"
  local status=0
  "$KOTLINC" "$@" >"$log" 2>&1 || status=$?
  sed '/Picked up/d' "$log"
  if [ "$status" -ne 0 ]; then
    echo "GAGAL KOMPILASI ($label), kode keluar $status. Proses dihentikan." >&2
    exit 1
  fi
}

echo "== Kompilator: $("$KOTLINC" -version 2>&1 | sed '/Picked up/d' | head -1) =="

MAIN_SRC=$(find "$ROOT/core/src/main" -name '*.kt' | sort)
TEST_SRC=$(find "$ROOT/core/src/test" -name '*.kt' | sort)

echo "== Kompilasi core/main =="
# shellcheck disable=SC2086
compile main -jvm-target 17 -d "$OUT/main" $MAIN_SRC
# Hitung penuh (wc -l membaca semua masukan); 'grep -q' di bawah pipefail bisa memberi SIGPIPE palsu.
MAIN_CLASSES=$(find "$OUT/main" -name '*.class' | wc -l)
if [ "$MAIN_CLASSES" -eq 0 ]; then
  echo "GAGAL: kompilasi core/main tidak menghasilkan kelas." >&2; exit 1
fi

echo "== Kompilasi core/test + runner =="
# shellcheck disable=SC2086
compile test -jvm-target 17 -cp "$OUT/main:$STDLIB/kotlin-test.jar" -d "$OUT/test" \
  $TEST_SRC "$ROOT/tools/local-test/StubJunit.kt" "$ROOT/tools/local-test/MiniRunner.kt"
TEST_CLASSES=$(find "$OUT/test" -name '*.class' | wc -l)
if [ "$TEST_CLASSES" -eq 0 ]; then
  echo "GAGAL: kompilasi core/test tidak menghasilkan kelas." >&2; exit 1
fi

echo "== Menjalankan =="
RUN_STATUS=0
java -cp "$OUT/main:$OUT/test:$STDLIB/kotlin-stdlib.jar:$STDLIB/kotlin-test.jar" MiniRunnerKt "$OUT/test" \
  >"$OUT/run.log" 2>&1 || RUN_STATUS=$?
sed '/Picked up/d' "$OUT/run.log"

# Hitung ulang dari keluaran mentah; jangan percaya ringkasan saja.
PASS_LINES=$(grep -c '^PASS ' "$OUT/run.log" || true)
FAIL_LINES=$(grep -c '^FAIL ' "$OUT/run.log" || true)
EXPECTED=$(cat $TEST_SRC | grep -cE '^[[:space:]]*@Test([[:space:]]|$)' || true)

echo
echo "Diharapkan (anotasi @Test di sumber): $EXPECTED"
echo "Dijalankan lulus (baris PASS)        : $PASS_LINES"
echo "Dijalankan gagal (baris FAIL)        : $FAIL_LINES"

if [ "$RUN_STATUS" -ne 0 ]; then
  echo "GAGAL: runner berakhir dengan kode keluar $RUN_STATUS." >&2; exit 1
fi
if [ "$FAIL_LINES" -ne 0 ]; then
  echo "GAGAL: ada tes yang gagal." >&2; exit 1
fi
if [ "$EXPECTED" -eq 0 ] || [ "$PASS_LINES" -ne "$EXPECTED" ]; then
  echo "GAGAL: jumlah tes yang lulus ($PASS_LINES) tidak sama dengan jumlah @Test di sumber ($EXPECTED)." >&2; exit 1
fi
echo "OK: semua $PASS_LINES tes lulus."
