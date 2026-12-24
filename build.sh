#!/bin/bash
# KCube Maven Goals 플러그인 빌드 스크립트.
#
# 사용법:
#   ./build.sh                 dist/ 에 jar 빌드
#   ./build.sh --install       빌드 후 ECLIPSE_HOME 의 dropins 에 설치
#   ./build.sh --test          단위 테스트(test/)만 컴파일해서 실행 (ECLIPSE_HOME 의 JUnit 번들 사용)
#
# 환경변수(생략 시 자동 탐지):
#   ECLIPSE_HOME  Eclipse.app/Contents/Eclipse 경로 (컴파일 클래스패스 + 설치 대상).
#                 생략하면 가장 최신 버전을 쓴다. --install 은 Eclipse 가 여러 개면 지정해야 한다.
#   JAVA_HOME     JDK 17 이상 (--release 17 로 컴파일)
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT/com.kcube.mavenview"

ECLIPSE_HOME="${ECLIPSE_HOME:-}"
if [ -z "$ECLIPSE_HOME" ]; then
	# 앱 이름과 상관없이 m2e 가 들어 있는 Eclipse 를 모두 찾아 "버전<TAB>경로"로 모은다(버전 오름차순).
	FOUND="$(for c in /Applications/*clipse*.app "$HOME"/Applications/*clipse*.app "$HOME"/eclipse/*/*clipse*.app; do
		c="$c/Contents/Eclipse"
		compgen -G "$c/plugins/org.eclipse.m2e.core_*" >/dev/null || continue
		printf '%s\t%s\n' "$(sed -n 's/^version=//p' "$c/.eclipseproduct" 2>/dev/null | tr -d '\r')" "$c"
	done | sort -t. -k1,1n -k2,2n -k3,3n)"
	# 설치는 그 Eclipse 의 dropins 를 바꾸는 일이므로, 여러 개면 임의로 고르지 않는다.
	if [ "${1:-}" = "--install" ] && [ "$(echo "$FOUND" | wc -l)" -gt 1 ]; then
		echo "Eclipse 가 여러 개입니다. 설치할 곳을 ECLIPSE_HOME 으로 지정하세요:"
		echo "$FOUND" | while IFS="$(printf '\t')" read -r v c; do echo "  ECLIPSE_HOME=\"$c\" ./build.sh --install   # $v"; done
		exit 1
	fi
	ECLIPSE_HOME="$(echo "$FOUND" | tail -1 | cut -f2)"
fi
[ -d "${ECLIPSE_HOME:-/nonexistent}/plugins" ] || { echo "m2e 가 설치된 Eclipse 를 찾지 못했습니다. ECLIPSE_HOME 을 지정하세요 (…/Eclipse.app/Contents/Eclipse)"; exit 1; }
echo "Eclipse: $ECLIPSE_HOME"

if [ -z "${JAVA_HOME:-}" ] && [ -x /usr/libexec/java_home ]; then
	JAVA_HOME="$(/usr/libexec/java_home -v 17+ 2>/dev/null || true)"
fi
JAVAC="${JAVA_HOME:+$JAVA_HOME/bin/}javac"; JAR="${JAVA_HOME:+$JAVA_HOME/bin/}jar"

VERSION="$(sed -n 's/^Bundle-Version: *//p' META-INF/MANIFEST.MF | tr -d "\r" | sed "s/\.qualifier$//")"
OUT="$ROOT/dist/com.kcube.mavenview_${VERSION}.jar"
# 같은 1.0.0 이어도 빌드마다 qualifier(타임스탬프)를 붙여, Eclipse 가 옛 번들과 새 번들을 구분하게 한다.
QUALIFIER="${QUALIFIER:-$(date +%Y%m%d%H%M)}"
BUILD="$(mktemp -d)"
trap 'rm -rf "$BUILD"' EXIT

# 크기 0인 손상된 jar 는 제외한다.
CP="$(find "$ECLIPSE_HOME/plugins" -name '*.jar' -size +0 | tr '\n' ':')"
if [ "${1:-}" = "--test" ]; then
	# 최근 Eclipse 에는 JUnit 5 와 6 이 함께 들어 있다. 섞이면 NoSuchMethodError 로 모두 실패하므로 한 버전만 골라 쓴다(5 우선).
	# 번들 이름은 junit-jupiter-api_5.14.1.jar 또는 org.junit.jupiter.api_5.9.3.jar 형태다.
	JUNIT_VERSIONS="$(echo "$CP" | tr ':' '\n' | sed -nE 's#.*/(org\.)?junit[-.]jupiter[-.]api_([0-9]+\.[0-9]+)\.[^/]*\.jar$#\2#p' | sort -t. -k1,1n -k2,2n)"
	JUPITER="$(echo "$JUNIT_VERSIONS" | sed -n '/^5\./p' | tail -1)"
	JUPITER="${JUPITER:-$(echo "$JUNIT_VERSIONS" | tail -1)}"
	[ -n "$JUPITER" ] || { echo "ECLIPSE_HOME 에 JUnit 5 이상이 없습니다: $ECLIPSE_HOME"; exit 1; }
	# JUnit 5.N 의 platform 번들은 1.N 이고, 6 부터는 버전이 같다.
	PLATFORM="$JUPITER"; [ "${JUPITER%%.*}" = 5 ] && PLATFORM="1.${JUPITER#*.}"
	JUNIT_CP="$(find "$ECLIPSE_HOME/plugins" \( -name "*junit[-.]jupiter[-.]*_$JUPITER.*.jar" -o -name "*junit[-.]platform[-.]*_$PLATFORM.*.jar" \) -size +0 | tr '\n' ':')"
	CP="$(echo "$CP" | tr ':' '\n' | sed -E '/\/(org\.)?junit[-.](jupiter|platform|vintage)[-.][^/]*$/d' | tr '\n' ':')"
	echo "JUnit $JUPITER"
	echo "compile main + test ..."
	"$JAVAC" --release 17 -encoding UTF-8 -cp "$CP$JUNIT_CP" -d "$BUILD" $(find src test -name '*.java')
	(cd src && find . -type f ! -name '*.java' -exec sh -c 'mkdir -p "$1/$(dirname "$2")" && cp "$2" "$1/$2"' _ "$BUILD" {} \;)
	"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$BUILD:$CP$JUNIT_CP" com.kcube.mavenview.services.TestRunner
	exit $?
fi
echo "compile (--release 17) ..."
"$JAVAC" --release 17 -encoding UTF-8 -cp "$CP" -d "$BUILD" $(find src -name '*.java')
cp -R icons "$BUILD/icons"; cp plugin.xml plugin*.properties "$BUILD/"
(cd src && find . -type f ! -name '*.java' -exec sh -c 'mkdir -p "$1/$(dirname "$2")" && cp "$2" "$1/$2"' _ "$BUILD" {} \;)
mkdir -p "$ROOT/dist"
# MANIFEST 의 버전에 .qualifier 가 있든 없든 "버전.QUALIFIER" 로 바꾼다(줄 끝의 CR 은 유지).
sed "s/^Bundle-Version: [^[:cntrl:]]*/Bundle-Version: ${VERSION}.${QUALIFIER}/" META-INF/MANIFEST.MF > "$BUILD/MANIFEST.MF"
"$JAR" --create --file "$OUT" --manifest "$BUILD/MANIFEST.MF" -C "$BUILD" com -C "$BUILD" icons -C "$BUILD" plugin.xml -C "$BUILD" plugin.properties -C "$BUILD" plugin_ko.properties -C "$BUILD" plugin_ja.properties -C "$BUILD" plugin_zh.properties
echo "built: $OUT (Bundle-Version ${VERSION}.${QUALIFIER})"

if [ "${1:-}" = "--install" ]; then
	# dropins 에 옛 버전이 남아 있으면 Eclipse 가 그쪽을 로드해 새 빌드가 무시되므로, 기존 설치본을 모두 치운다.
	for old in "$ECLIPSE_HOME"/dropins/com.kcube.mavenview*; do
		[ -e "$old" ] || continue
		echo "removing old install: $old"
		rm -rf "$old"
	done
	command cp -f "$OUT" "$ECLIPSE_HOME/dropins/"
	echo "installed to $ECLIPSE_HOME/dropins (Eclipse 를 -clean 으로 재시작하세요)"
fi
