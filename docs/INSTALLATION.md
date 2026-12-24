# KCube Maven Goals — 설치 방법

배포 파일: `com.kcube.mavenview_<버전>.jar` 하나만 있으면 됩니다. GitHub Releases에서 내려받거나, 저장소에서 `./build.sh`를 실행하면 `dist/`에 생성됩니다(`dist/`는 Git에 포함되지 않음). 외부 3rd-party 라이브러리에 의존하지 않고 Eclipse 표준 번들만 사용하므로, 이 jar 파일 하나를 복사하는 것만으로 설치가 끝납니다.

## 사전 조건

- Eclipse가 **Java 17 이상**의 JVM으로 구동될 것.
- **m2e(Maven Integration for Eclipse)**가 설치되어 있을 것. "Eclipse IDE for Enterprise Java and Web Developers" 등 Java EE 계열 패키지에는 기본 포함되어 있습니다. (`Help > About Eclipse IDE > Installation Details`에서 "m2e"로 검색해 확인 가능)
- (외부 `mvn` 실행 모드를 쓸 경우에만) PATH에 Maven이 설치되어 있을 것. 체크 해제 시에는 Eclipse 내장 Maven을 쓰므로 별도 설치가 필요 없습니다.

## macOS

1. jar 파일을 Eclipse 설치 폴더의 `dropins`에 복사합니다.

   ```bash
   cp dist/com.kcube.mavenview_<버전>.jar /Applications/<Eclipse 앱 이름>.app/Contents/Eclipse/dropins/
   ```

   예: `/Applications/Eclipse.app/Contents/Eclipse/dropins/`

   (`dropins` 폴더가 없으면 직접 만들어도 됩니다. 하위 폴더 구조 없이 jar 파일을 바로 넣어도 Eclipse가 인식합니다.)

2. Eclipse를 **완전히 종료**한 뒤 `-clean` 옵션으로 다시 실행합니다(새로 추가된 dropin을 인식시키기 위함).

   ```bash
   open -n /Applications/<Eclipse 앱 이름>.app --args -data <워크스페이스 경로> -clean
   ```

   또는 Eclipse 아이콘으로 평소처럼 실행한 뒤 터미널 없이 아래 방법으로도 가능합니다: Eclipse 실행 파일을 직접 `-clean` 인자와 함께 실행.

## Windows

1. jar 파일을 Eclipse 설치 폴더의 `dropins` 폴더에 복사합니다.

   예: `C:\eclipse\dropins\com.kcube.mavenview_<버전>.jar`

   (설치 폴더는 Eclipse 바로가기 속성이나 작업 관리자에서 `eclipse.exe` 경로로 확인할 수 있습니다. `dropins` 폴더가 없으면 새로 만들어도 됩니다.)

2. Eclipse를 완전히 종료한 뒤, `-clean` 옵션을 붙여 다시 실행합니다.

   - 명령 프롬프트(cmd)에서:
     ```cmd
     "C:\eclipse\eclipse.exe" -clean
     ```
   - 또는 바탕화면 바로가기를 복사해 "대상(T)" 필드 맨 뒤에 ` -clean`을 추가한 뒤 그 바로가기로 한 번 실행합니다. 이후엔 원래 바로가기로 평소처럼 실행해도 됩니다 (dropin은 한 번만 `-clean`으로 인식시키면 됨).

## 설치 확인

1. 메뉴 `Window > Show View > Other…` 선택.
2. 검색창에 `Maven Goals` 입력 → 선택 후 `Open`.
3. Project Explorer의 프로젝트나 `pom.xml`, 또는 Finder/탐색기의 `pom.xml` 파일이나 프로젝트 폴더를 뷰로 끌어다 놓아 등록합니다. 폴더나 프로젝트를 놓으면 그 바로 아래의 `pom.xml`이 등록됩니다.
4. 등록된 프로젝트 트리에서 lifecycle phase나 plugin goal을 더블클릭하면 Maven이 실행되고 Console에 결과가 출력됩니다.

## 간단 사용법

전체 기능은 [사용 매뉴얼](MANUAL.md)을 참고하세요.

| 툴바 버튼 | 기능 |
|---|---|
| ☐ `mvn` (체크박스, 맨 왼쪽) | 체크: 외부 `mvn`(PATH) 사용 / 해제: Eclipse 내장 Maven(m2e) 사용 |
| ▶ Run | 트리에서 선택한 goal 실행 (더블클릭과 동일) |
| ■ Stop | 실행 중인 빌드 중지 (외부 `mvn`, 내장 Maven 모두). 순서대로 실행 중이면 남은 빌드도 시작하지 않음 |
| Update Maven Project | 선택한 프로젝트의 pom.xml을 다시 읽고 의존성 재해석 (워크스페이스 프로젝트만) |
| Remove | 선택한 프로젝트를 목록에서 제거 |
| Refresh All | 등록된 모든 pom.xml 재파싱 |
| Expand All / Collapse All | 트리 펼치기/접기 (노드 선택 시 그 하위만 펼침) |

**검색창**(트리 위): 키워드를 입력하면 이름/goal이 일치하는 항목만 표시되고(일치 없는 프로젝트는 숨김) 결과가 자동으로 펼쳐집니다. `Esc` 또는 X 버튼으로 해제합니다.

**즐겨찾기 / 최근 실행**: 실행 가능한 노드를 우클릭 → `Add to Favorites`로, 또는 툴바의 별(★) 버튼을 눌러 선택한 goal을 `★` 즐겨찾기에 등록/해제합니다. 툴바의 즐겨찾기 드롭다운에서 즐겨찾기와 최근 실행한 goal 10개를 바로 다시 실행할 수 있습니다. 펼침 상태와 검색어는 Eclipse를 재시작해도 복원됩니다.

**Run with Options**: 노드 우클릭 → `Run with Options...`에서 goal 수정, 프로파일(`-P`), `-DskipTests`, `-o`, `-U`, 추가 인자를 지정해 실행합니다. 프로젝트 노드에서도 쓸 수 있습니다(기본 `clean install`).

**여러 goal 한 번에 실행**: Cmd/Ctrl 또는 Shift로 goal을 여러 개 선택하고 Enter, ▶ Run 또는 우클릭 → `Run: ...`을 누르면 트리 순서대로 이어 붙여 한 번에 실행합니다(예: `clean package`). 여러 프로젝트에 걸쳐 선택하면 어떻게 실행할지 묻습니다. `Run in Order`는 의존 순서대로 하나씩 실행하고 실패하면 멈추며, `Run at the Same Time`은 모두 동시에 시작합니다.

**pom.xml / 폴더 / 터미널 열기**: 노드 우클릭 → `Open pom.xml`, `Open Folder`, `Open in Terminal`. 플러그인이나 execution 노드에서 열면 pom.xml의 해당 선언 줄로 이동합니다.

**디버그 실행**: 우클릭 → `Debug`(또는 `Run with Options...`의 `Debug`). Maven 자신뿐 아니라 테스트(surefire/failsafe)와 `spring-boot:run`이 따로 띄우는 JVM도 Eclipse 디버거에 연결됩니다. pom.xml에 surefire의 `debugForkedProcess`나 Spring Boot의 `jvmArguments`를 직접 적어 두었다면 그 값이 우선하여 연결되지 않을 수 있습니다.

**즐겨찾기 이름과 편집**: 즐겨찾기 우클릭 → `Edit Favorite...`에서 이름과 명령(goal, 옵션)을 바꿉니다. `Run with Options...`의 `Save to Favorites...`는 지금 고른 옵션까지 함께 즐겨찾기로 저장합니다.

**즐겨찾기 단축키**: `Alt+Shift+1`~`9`(macOS: `Option+Shift+1`~`9`)로 앞의 즐겨찾기 9개를 바로 실행합니다. 번호는 트리의 즐겨찾기 옆에 표시되고, 우클릭 → `Shortcut Number`에서 바꿀 수 있습니다. 마지막에 실행한 goal은 `Alt+Shift+F9`로 다시 실행합니다.

**즐겨찾기 내보내기/가져오기**: 뷰 메뉴(⋮) → `Export Favorites...` / `Import Favorites...`. 가져올 때 pom.xml 경로로 프로젝트를 찾고, 없으면 뷰에 등록된 프로젝트 중 `groupId:artifactId`가 같은 것을 찾습니다. 이미 있는 즐겨찾기는 바꾸지 않습니다. 내보낸 파일에는 pom.xml의 절대 경로가 들어 있으니 공유할 때 참고하세요.

**테스트 하나만 실행**: Java 편집기에서 테스트 메서드나 클래스에 커서를 두고 `Alt+Shift+F10`(macOS: `Option+Shift+F10`)을 누르거나 우클릭 → `Run Test with Maven`. 뷰에 등록된 멀티 모듈 프로젝트의 모듈이면 루트에서 의존 모듈과 함께 실행합니다.

**테스트 결과 보기**: 우클릭 → `Open Test Results in JUnit View`. surefire/failsafe 결과를 Eclipse JUnit 뷰로 엽니다. 환경 설정에서 켜면 테스트를 실행한 빌드가 끝날 때 자동으로 열립니다(기본값 꺼짐).

**mvn 명령 복사**: goal이나 즐겨찾기 우클릭 → `Copy mvn Command`. 체크한 프로파일과 기본 인자까지 붙은 `mvn -f ...` 명령을 복사하므로 터미널에 붙여 넣어 실행할 수 있습니다.

**프로파일**: `Profiles` 노드에서 체크한 프로파일은 그 프로젝트와 하위 모듈의 모든 실행에 `-P`로 붙습니다. 명령에 `-P`가 이미 있으면 그대로 둡니다.

**빌드 상태와 이어서 실행**: 마지막 빌드의 결과와 걸린 시간이 트리에 표시됩니다. 멀티 모듈 빌드가 실패하면 우클릭 → `Resume from :모듈`로 실패한 모듈부터 이어서 실행합니다.

**외부 mvn 콘솔**: 오류, 경고, 성공 여부를 색으로 구분하고, 컴파일 오류의 `파일:[줄,열]`을 누르면 해당 소스 줄로 이동합니다. 10초 이상 걸린 빌드가 끝나면 알림이 뜹니다(환경 설정에서 끌 수 있음).

**모듈을 루트에서 실행**: 하위 모듈의 phase를 우클릭 → `Run from Root (-pl 모듈 -am)`. 루트 pom에서 실행하면서 그 모듈이 의존하는 모듈도 함께 빌드하므로, 형제 모듈을 미리 install 하지 않아도 됩니다. 여러 모듈에서 같은 phase를 골라 한 번에 실행할 수도 있고, 모듈 자체를 우클릭하면 옵션을 정해 실행할 수 있습니다. 플러그인 goal에는 이 메뉴가 나오지 않습니다(`-am`으로 딸려 온 모듈에서도 goal이 실행되기 때문).

**상속된 플러그인 표시**: 뷰 메뉴(⋮) → `Show Inherited Plugins (Effective POM)`. 부모 POM에서 물려받은 플러그인과 packaging이 기본으로 쓰는 플러그인까지 보여 줍니다(기본값 꺼짐). 부모 POM을 원격 저장소에서 내려받아야 하면 시간이 걸릴 수 있습니다. 읽지 못한 프로젝트는 `Plugins ⚠`로 표시하고 이유를 툴팁에 보여 줍니다. 트리에 등록되지 않은 부모 POM을 고쳤을 때는 새로고침을 눌러야 반영됩니다.

**환경 설정**: `Preferences > Maven > Maven Goals`(뷰 메뉴의 `Preferences...`로도 열림)에서 Maven 실행 파일, Maven을 실행할 `JAVA_HOME`(외부 mvn과 내장 Maven 모두), `mvnw` 우선 사용 여부, 모든 실행에 덧붙일 기본 인자(예: `-ntp`)를 지정합니다. 경로를 비워 두면 자동으로 찾습니다. 내장 Maven에서 쓸 `JAVA_HOME`이 Eclipse의 Installed JREs에 없으면 자동으로 등록됩니다.

**언어**: 기본은 영어이며, Eclipse를 한국어/일본어/중국어(간체) 환경(OS 언어 또는 `-nl ko`, `-nl ja`, `-nl zh`)으로 실행하면 메뉴/툴팁/대화상자가 해당 언어로 표시됩니다.

**멀티 모듈**: 부모 pom을 등록하면 `<modules>`에 선언된 하위 모듈이 `Modules` 폴더 아래에 프로젝트로 함께 표시됩니다.

등록한 pom.xml 목록은 워크스페이스별로 저장되어, Eclipse를 재시작해도 유지됩니다.

## 문제 해결

- **뷰가 비어있음**: 아직 등록한 pom.xml이 없는 상태입니다. `pom.xml` 파일이나 프로젝트를 뷰로 끌어다 놓아 등록해주세요.
- **더블클릭해도 실행 안 됨 / "mvn을 찾을 수 없음" 오류**: 체크박스가 **체크(외부 mvn)** 상태인데 PATH에 mvn이 없는 경우입니다. 체크를 해제해 Eclipse 내장 Maven을 쓰거나, 터미널에서 `mvn -v`로 설치를 확인하세요.
- **업데이트한 jar를 넣었는데 변경이 반영 안 됨**: `dropins/` 안에 같은 플러그인이 두 군데 이상 있으면(예: 하위 폴더 `com.kcube.mavenview/eclipse/plugins/` 안의 옛 jar) 옛 것이 로드될 수 있습니다. 옛 복사본을 `dropins` 밖으로 옮기고 jar 하나만 남긴 뒤 `-clean`으로 재실행하세요.
- **업데이트 사이트로 설치한 적이 있는데 `dropins` jar가 무시됨 / 뷰가 사라짐**: p2로 설치된 `KCube Maven Goals`(feature)와 `dropins`의 jar가 같은 플러그인이라 충돌합니다. `plugins/`의 jar를 직접 지우지 말고, `Help > About Eclipse IDE > Installation Details > Installed Software`에서 **KCube Maven Goals를 Uninstall**하고 재시작한 뒤 `dropins` jar 하나만 남기세요. 설치는 한 가지 방식만 사용하세요.
- **dropin이 인식 안 됨**: 반드시 Eclipse를 완전히 종료(백그라운드에 남아있지 않은 상태)한 뒤 `-clean`으로 재실행해야 합니다. 같은 워크스페이스를 가리키는 Eclipse 인스턴스가 이미 떠 있으면 새 인스턴스가 "workspace in use" 상태로 무시될 수 있습니다.
- **뷰가 아예 안 보임 (Java 버전 불일치)**: Eclipse가 도는 Java보다 높은 버전용으로 빌드된 jar면 번들이 resolve되지 않아 조용히 무시됩니다. 이 jar는 **Java 17 이상**이면 됩니다. 확인: `eclipse.ini`의 `-vm`(없으면 내장 JRE) 버전, 또는 `Help > About Eclipse IDE > Installation Details > Configuration`의 `java.version`.
- **macOS에서 Eclipse가 아예 실행되지 않음 (`open` 시 "Launch failed", `launchd job spawn failed`)**: 앱 번들 파일(예: `Info.plist`)을 수정해 코드 서명이 깨진 경우입니다. `codesign --verify --deep --strict -vv /Applications/<Eclipse>.app`로 확인하고, 아래처럼 ad-hoc 재서명하면 실행됩니다.
  ```bash
  codesign --force --sign - --preserve-metadata=entitlements,flags,identifier /Applications/<Eclipse>.app
  ```
  또한 `.app` 번들 안에 파일을 추가(예: `eclipse.ini.bak`)하는 것도 서명을 깨뜨릴 수 있으니 백업은 번들 밖에 두세요.
- **툴바 버튼이 아이콘 없이 텍스트로 나옴**: 다른 번들의 아이콘 경로가 Eclipse/m2e 버전마다 다를 수 있습니다(`.png` ↔ `.svg`). Update Maven Project 아이콘은 jar에 직접 포함해 해결했습니다.
