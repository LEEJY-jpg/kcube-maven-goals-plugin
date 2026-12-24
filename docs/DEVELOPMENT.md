# KCube Maven Goals — 개발 내역

Eclipse Maven lifecycle/plugin goal 트리 뷰 플러그인. Ant View처럼 여러 `pom.xml`을 등록해두고, 각 project를 최상위 노드로 하여 lifecycle phase와 plugin goal을 트리로 보여주고 더블클릭으로 실행한다.

## 구조

Tycho 멀티 모듈 프로젝트다.

```
pom.xml                          부모 pom (Tycho, Eclipse 2023-09 p2 리포지토리)
com.kcube.mavenview/             플러그인 번들 (eclipse-plugin) — 소스, plugin.xml, icons, test
com.kcube.mavenview.tests/       단위 테스트 fragment (eclipse-test-plugin) — 번들의 test/ 소스를 mvn verify에서 실행, 배포 제외
com.kcube.mavenview.feature/     Feature (eclipse-feature)
com.kcube.mavenview.update-site/ p2 업데이트 사이트 (eclipse-repository, category.xml)
build.sh                         Eclipse 설치본 기반 빠른 jar 빌드 (dropins 용)
```

플러그인 소스 레이아웃(`com.kcube.mavenview/` 기준):

```
src/com/kcube/mavenview/
  model/MavenGoal.java        트리 노드 모델 (PROJECT/LIFECYCLE/PLUGIN/GOAL/EXECUTION/MODULES/PROFILES/PROFILE)
  services/MavenPomParser.java   pom.xml 파싱 → MavenGoal 트리 생성
  services/MavenExecutor.java    goal 실행 (외부 mvn 또는 내장 m2e 둘 다 지원)
  views/MavenGoalsView.java      뷰 UI, 툴바, 등록 목록 관리
  views/SelectionTracker.java, PomDropSupport.java   선택 추적, 드래그 앤 드롭
  views/MavenGoalLabelProvider.java, ViewToolbar.java, TreeExpansion.java   노드 표시, 툴바, 펼침 상태 저장/복원
  views/MavenGoalsPreferencePage.java, RunOptionsDialog.java, FavoriteDialog.java   환경 설정 페이지, 대화상자
  services/PomRegistry.java      등록된 pom의 모델 (파싱된 트리, 변경 감시, 저장)
  services/PomRegistryStore.java, PomWatcher.java    등록 목록 저장, pom 변경 감지
  services/PomProperties.java, KnownGoals.java, GoalDescriptions.java   ${...} 치환, 대표 goal 목록, 툴팁 설명
  services/EffectivePom.java, EffectivePomCache.java 상속된 플러그인 계산과 캐시
  services/MavenSettings.java, ViewPreferences.java  환경 설정 값, 뷰 상태 저장
  services/GoalHistory.java, HistoryStore.java       즐겨찾기/최근 실행 목록과 저장 파일
  services/BuildConsole.java, BuildLog.java          외부 mvn 콘솔의 색/링크/완료 알림, 로그 해석
  services/BuildStatus.java, ResumeHint.java         빌드 상태, 실패한 모듈부터 이어서 실행
  services/ModuleRun.java, ProfileSelection.java     모듈을 루트에서 실행, 체크한 프로파일 적용
  services/MavenDebug.java       Maven과 그 자식 JVM을 디버거에 연결
  services/WorkspaceRefresh.java 빌드가 끝난 프로젝트를 workspace에서 새로고침
  services/TestReports.java, TestResults.java        테스트 결과 수집/병합, JUnit 뷰로 열기
  services/TestSelector.java, views/EditorTest.java  편집기 커서 위치의 테스트를 -Dtest 명령으로 변환
  services/BuildOrder.java, BuildQueue.java          여러 프로젝트의 의존 순서 정렬, 순차 실행
  services/ShellCommand.java, FavoritesFile.java     mvn 명령 복사, 즐겨찾기 내보내기/가져오기
  services/EmbeddedJre.java      JAVA_HOME 설정을 내장 Maven의 JRE로 변환
  handlers/RefreshHandler.java   커맨드(Cmd/Ctrl+Shift+F5) → 전체 새로고침
  handlers/RunLastHandler.java   커맨드(Alt+Shift+F9) → 마지막 goal 다시 실행
  handlers/RunFavoriteHandler.java, FavoriteNumbers.java   커맨드(Alt+Shift+1~9) → 즐겨찾기 실행
  handlers/RunTestHandler.java   커맨드(Alt+Shift+F10) → 편집기의 테스트 실행
```

## 주요 기능 및 변경 이력

### 1. 기본 버그 수정
- `RefreshHandler.java`에 `HandlerUtil` import 누락 → 컴파일 불가 상태였던 것을 수정.
- `MANIFEST.MF`에 `org.eclipse.ui.console` 의존성이 빠져 있어 goal 실행 시 `NoClassDefFoundError` 발생 → Require-Bundle에 추가.

### 2. Ant View 스타일로 구조 변경
- 기존에는 Eclipse 선택(selection)에 따라 pom.xml 하나만 자동으로 읽어오는 구조였음.
- 여러 pom.xml을 **등록**하고, 각각을 트리의 최상위(PROJECT) 노드로 보여주도록 전면 리팩터링.
  - `MavenGoal`에 `pomFile` 필드와 `resolvePomFile()`(부모를 거슬러 올라가 소속 pom.xml을 찾음) 추가.
  - `MavenPomParser.parseProject(File)`가 PROJECT 루트 노드부터 Lifecycle/Plugins 하위 트리까지 한 번에 생성.
  - `MavenModel` 클래스는 더 이상 필요 없어 삭제.
  - `MavenGoalsView`가 `LinkedHashMap<pom경로, MavenGoal루트>`로 등록 목록을 관리.
- 등록 목록은 Eclipse workspace preferences(`InstanceScope`)에 저장되어 재시작해도 유지됨.

### 3. 등록 방법 다양화
> 현재는 툴바의 **Add POM File...** / **Add from Selection** 버튼을 숨겨(`ViewToolbar`에서 `toolbar.add` 주석 처리) **드래그 앤 드롭으로만** 등록한다. 관련 코드(`PomAdder`, `PomScanner`, `SelectionTracker`)는 남아 있어 주석을 풀면 다시 쓸 수 있다. 아래의 두 버튼 설명(14, 17절, 알려진 제한사항 포함)은 그 기준이다.

- 툴바 **Add POM File...**: 파일 다이얼로그로 디스크에서 pom.xml 선택(다중 선택 가능).
- 툴바 **Add from Selection**: Project/Package Explorer 등 **다른 뷰**에서 마지막으로 선택했던 리소스의 pom.xml을 등록.
  - 최초 구현 시, 버튼을 누르는 순간 포커스가 본 뷰로 넘어가며 Eclipse 전역 선택 서비스가 "현재 활성 파트의 선택"(본 뷰 자신의 트리)을 반환하는 버그가 있었음 → 다른 파트의 선택을 별도 리스너로 계속 추적/캐시하도록 수정.
- **드래그 앤 드롭**: Finder나 Project Explorer에서 pom.xml 파일 또는 프로젝트 폴더를 뷰에 끌어다 놓으면 자동 등록(`FileTransfer` + `ResourceTransfer` 모두 지원).

### 4. 트리 UX 개선
- 최상위 프로젝트 노드는 이름순(대소문자 무시) 정렬. 하위 Lifecycle phase 순서·Plugin 선언 순서는 원본 그대로 유지.
- **Expand All / Collapse All** 버튼 추가(Eclipse 표준 아이콘 재사용). Expand All은 트리에서 노드(자식이 있는)를 선택한 상태면 그 하위만 펼치고, 선택이 없으면 전체를 펼침.
- Plugin 항목(`groupId:artifactId`)은 너무 길어 가독성이 떨어져, **artifactId만 Bold로 표시**하도록 커스텀 LabelProvider 적용.

### 5. Maven 실행 방식 — 외부 mvn ↔ Eclipse 내장 Maven 전환 가능
- 처음에는 `ProcessBuilder`로 외부 `mvn`을 직접 호출했으나, GUI로 띄운 Eclipse(`open` 명령 실행)는 로그인 셸의 PATH(`.zshrc` 등, Homebrew 설치 경로 등)를 상속받지 못해 `mvn`을 못 찾는 문제 발생.
  - 해결: 최초 실행 시 사용자의 로그인 셸(`$SHELL -ilc`)을 한 번 띄워 PATH를 읽어와 캐시, 이후 모든 외부 mvn 실행에 재사용.
- Eclipse에 이미 내장된 m2e Maven 런타임을 그대로 쓰는 방법도 추가:
  - m2e의 Maven 런치 설정(`org.eclipse.m2e.Maven2LaunchConfigurationType`)을 프로그래밍적으로 생성/실행 — "Run As > Maven Build"와 동일한 경로. Eclipse가 Console도 자동으로 관리해줌.
  - (참고용 검토: `MavenCli`를 직접 임베딩해 별도 JVM으로 실행하는 방법도 테스트했으나 commons-cli/slf4j/guava 등 흩어진 의존성을 일일이 모아야 해서 이식성이 떨어져 채택하지 않음.)
- 툴바 맨 왼쪽에 **네이티브 체크박스(`☐ mvn`)**를 추가해 두 방식을 토글 가능하게 함. 체크 시 외부 mvn, 해제 시 Eclipse 내장 Maven. 선택 상태는 workspace preferences에 저장.

### 5-1. 실행 안정성 버그 수정
- **execution 바인딩 버그**: `<execution id="js"><goals><goal>run</goal></goals></execution>` 처럼 특정 execution에 바인딩된 goal(`js:run` 등)을 더블클릭하면, 해당 execution의 `<configuration>`이 아니라 플러그인의 **기본(default-cli) 실행**이 돌아가는 문제가 있었음(예: antrun의 경우 "No Ant target defined - SKIPPED"). 원인은 goal 문자열을 `group:artifact:goal` 형태로만 만들어 어떤 execution인지 지정하지 않았기 때문.
  - 수정: Maven 3.3.1+가 지원하는 `group:artifact:goal@executionId` 문법을 사용해 특정 execution의 설정 그대로 실행되도록 변경 (`MavenPomParser.parsePlugins`).
- **mvn 탐색 견고화**: Dock/Finder로 Eclipse를 띄우는 경우처럼 로그인 셸 PATH 추정이 실패하거나 다르게 동작하는 환경을 대비해, `findMaven()`이 로그인 셸 PATH 안의 `mvn` 파일 존재/실행 가능 여부를 직접 확인하고, 실패 시 Homebrew(`/opt/homebrew/bin/mvn`, `/usr/local/bin/mvn`)·SDKMAN 경로를 순서대로 추가 확인하도록 보강.

### 6. Maven Update 버튼
- 툴바 맨 앞쪽에 **Update Maven Project** 버튼 추가(m2e의 update_dependencies 아이콘을 jar에 직접 포함 — m2e 버전별 png/svg 차이에 영향받지 않음).
- 선택한 프로젝트 노드의 pom.xml이 **워크스페이스에 임포트된 프로젝트와 매칭되면** `UpdateMavenProjectJob`으로 pom.xml 재로딩·의존성 재해석을 수행. 매칭되는 프로젝트가 없으면 Error Log에 경고만 남기고 종료.

### 6-1. Run 버튼
- 툴바에 초록 ▶ **Run** 버튼 추가. 트리에서 실행 가능한 goal(Lifecycle phase, plugin execution goal)을 선택한 뒤 누르면 더블클릭과 동일하게 실행됨. 실행 불가능한 노드(폴더성 노드 등)가 선택돼 있으면 아무 동작도 하지 않음.
- 더블클릭과 버튼이 `runSelectedGoal()` 하나를 공유하므로 외부 mvn/내장 Maven 모드 선택이 그대로 적용됨.
- 아이콘(`icons/run.png`)은 다른 번들(`org.eclipse.debug.ui`)에서 빌려오지 않고 이 플러그인 jar에 직접 포함시킴. 외부 번들 가용성에 의존하지 않고, `Require-Bundle`도 늘리지 않기 위함.
- (시도했다가 되돌린 것) Lifecycle/Plugins 노드를 접히지 않게 고정하는 기능은 사용성 이슈로 제거하고 원래대로 자유롭게 접고 펼 수 있게 복구함.

### 7. 아이콘/배포
- 모든 텍스트 버튼을 Eclipse 표준 공용 아이콘으로 교체(각각 적절한 아이콘을 Eclipse 자체 플러그인에서 재사용: Add, Delete, Refresh, Expand/Collapse All, External Tools, Update Dependencies 등). 마우스 오버 시 툴팁으로 기능명 표시.
- 배포용 단일 jar(`dist/com.kcube.mavenview_<버전>.jar`, Git 추적 제외) 산출 — 외부 3rd-party 의존성 없이 Eclipse 표준 번들만 사용하므로 다른 PC의 Eclipse `dropins`에 파일 하나만 복사하면 설치 가능.

### 8. Java 17 호환 빌드 (구버전 Eclipse 지원)
- 증상: Java 21용(`JavaSE-21`, class major 65)으로 빌드한 jar를 Java 17로 도는 Eclipse 2022-03에 넣으면 번들이 resolve되지 않아 **뷰가 조용히 안 나타남**.
- 조치: `Bundle-RequiredExecutionEnvironment`를 `JavaSE-17`로 낮추고 `javac --release 17`로 컴파일. 이제 Java 17 이상의 모든 Eclipse에서 로드됨(Eclipse 2022-03, 2024-09, 최신 Spring Tools 확인 대상).
- 17에서 컴파일되지 않던 코드 수정:
  - `MavenExecutor`: `Thread.startVirtualThread`(Java 21) → 데몬 `Thread`로 교체.
  - `MavenGoalsView`: m2e 버전별로 `UpdateMavenProjectJob` 생성자가 다름(2022=`IProject[]`, 2024 이후=`Collection<IProject>`) → `scheduleUpdate()`에서 리플렉션으로 둘 다 지원.
- Update Maven Project 아이콘 문제: m2e의 `icons/update_dependencies.svg`를 참조했으나 m2e 2022/2024 버전에는 `.png`만 있어 아이콘이 비고 텍스트로 표시됨 → `update_dependencies.png`(+`@2x`)를 이 플러그인 `icons/`에 포함하고 `com.kcube.mavenview` 번들에서 로드하도록 변경.

### 9. Goal 검색(필터)
- 트리 위에 검색 입력창(`SWT.SEARCH`, X 버튼 포함) 추가. 키워드를 입력하면 일치하는 goal만 남기고, 일치하는 goal이 없는 프로젝트는 숨김. 대소문자 구분 없음. Esc 또는 X 버튼으로 해제.
- `ViewerFilter`로 구현. 노드의 표시 이름·실행 문자열(`group:artifact:goal@id` 등)·플러그인 groupId/artifactId 중 하나라도 키워드를 포함하면 일치. 일치 노드의 조상(경로)은 함께 표시하고, 플러그인 노드가 일치하면 그 하위 execution도 모두 표시.
- **PROJECT(최상위) 노드의 이름은 매칭 대상에서 제외**해, 프로젝트명이 키워드와 같다는 이유로 하위 전체가 나오지 않도록 함.
- 필터 중에는 결과를 자동으로 모두 펼치고, 해제하면 기본 펼침 깊이(프로젝트 → Lifecycle/Plugins)로 복원.
- **성능 개선**: 노드가 수천 개일 때 입력이 느려지는 문제를 다음으로 완화.
  - 키 입력마다 바로 갱신하지 않고 입력이 200ms 멈춘 뒤 한 번만 적용(디바운스).
  - `ViewerFilter`가 노드마다 조상/후손을 다시 훑던 방식을 버리고, 검색어가 바뀔 때 트리를 **한 번 순회해 보일 노드 집합(identity set)을 계산**, 필터는 집합 조회만 수행. 노드별 소문자 검색 키는 캐시(`WeakHashMap`). pom 재파싱/제거 시 집합을 무효화.
  - 갱신 중 `setRedraw(false)`로 중간 그리기를 막음.
  - 결과가 1,000개를 넘으면 전부 펼치지 않고 플러그인 단계(깊이 3)까지만 펼침.
  - 참고: 12,000노드 합성 데이터에서 순수 필터 계산은 기존에도 10~20ms 수준이었고(새 방식 3~14ms, 결과 동일), 체감 지연의 주된 원인은 키 입력마다 반복되던 `refresh`/`expandAll`(SWT 항목 대량 생성)이었다.

### 10. 즐겨찾기 / 최근 실행 / 상태 저장
- 트리 우클릭 → `Add to Favorites` / `Remove from Favorites`. 즐겨찾기 노드는 `★` 접두사로 표시.
- 툴바 별(★) 버튼: 누르면 즐겨찾기/최근 실행 메뉴가 바로 열린다(메뉴 맨 위에서 선택한 goal을 즐겨찾기에 추가/해제). 선택한 goal이 즐겨찾기면 채워진 별, 아니면 빈 별 아이콘.
- 툴바 드롭다운(Favorites / Recent): 즐겨찾기와 최근 실행 10개를 보여주고, 선택하면 바로 실행. `Clear Recent`로 최근 목록 삭제.
- 목록은 workspace마다 `.metadata/.plugins/com.kcube.mavenview/history.properties`에 `pom경로<TAB>goal` 형태로 저장(`HistoryStore`). preference에 두면 Switch Workspace의 Copy Settings로 다른 workspace에 복사되기 때문. 예전 preference 값(`favoriteGoals`, `favoriteNames`, `recentGoals`)은 첫 실행 때 옮기며, 다른 workspace 폴더 안의 pom 항목은 버린다.
- 뷰 상태(펼침 노드, 검색어)는 `saveState`/`init`의 `IMemento`로 저장·복원 (워크벤치 종료/뷰 닫기 시점).

### 11. 멀티 모듈 / 실행 옵션 / 단위 테스트
- **멀티 모듈**: pom의 `<modules>`를 따라 하위 pom을 재귀 파싱해 `Modules` 폴더 아래 PROJECT 노드로 표시한다. 없는 모듈은 건너뛰고, 순환 참조는 정규 경로로 막는다. 모듈 노드에서 실행하면 해당 모듈의 pom으로 실행된다. (`Remove`는 최상위 프로젝트에만 적용)
- **Run with Options...**: 노드 우클릭. Goals(편집 가능; PROJECT 노드는 `clean install` 제안), Profiles(`-P`), `-DskipTests`, `-o`, `-U`, 추가 인자. 마지막에 쓴 옵션은 preference에 저장되고, 실행 결과는 최근 목록에도 들어간다. goal 문자열 자체가 옵션을 포함한 명령행이라 외부 mvn은 따옴표를 고려해 인자별로 분리해 실행한다.
- **파싱 범위와 한계**: 경량 DOM 파서라 effective pom이 아니다(뷰 메뉴에서 켜면 상속된 플러그인을 더해 보여 준다. 21절 참고). 플러그인은 `<build><plugins>`와 프로파일의 `<build><plugins>`만 읽고(`pluginManagement`/`reporting` 제외, 같은 플러그인은 하나로 합침), `${...}`는 `PomProperties`가 같은 pom의 `<properties>`와 `project.*`/`pom.*`/`project.parent.*`/`basedir`로만 푼다(풀 수 없으면 그대로 둔다). 부모 pom 상속, settings.xml, 환경/시스템 변수, 프로파일 활성 조건 평가는 하지 않는다. 이 한계는 README의 Limitations에도 적혀 있다. 정확한 effective pom이 필요해지면 m2e `MavenProject` 기반 전환을 별도로 검토한다(임포트되지 않은 pom 처리, 부모/의존성 해석 비용이 과제).
- **POM 파싱 개선**: `<name>`/`<artifactId>`/`<id>` 등을 직접 자식에서만 읽는다(의존성 안의 같은 이름 태그에 속지 않음).
- **단위 테스트**: `test/` (JUnit 5). `./build.sh --test` 로 실행하거나, `mvn verify`(Tycho)가 `com.kcube.mavenview.tests` fragment로 같은 소스를 실행한다(CI에서도 동일). 새 JUnit 패키지를 import하면 그 fragment의 `META-INF/MANIFEST.MF` Import-Package에도 추가해야 한다. 대상은 주로 UI에 의존하지 않는 `services` 클래스이고, 언어별 메시지 키가 서로 맞는지도 확인한다. Eclipse에서는 `.classpath`의 `test` 소스 폴더로 Run As > JUnit Test 가능.

### 12. 다국어(영어 기본 / 한국어·일본어·중국어)
- 기본은 영어, Eclipse 로케일이 한국어/일본어/중국어(`-nl ko|ja|zh`, 또는 OS 언어)면 해당 언어로 표시한다. 중국어는 간체 기준이며 번체(zh_TW) 환경에서도 같은 파일을 쓴다. 지원하지 않는 언어는 영어.
- 뷰/대화상자/툴바/콘솔 문자열: `src/com/kcube/mavenview/messages.properties`(영어), `messages_ko/ja/zh.properties`(UTF-8). `Messages.get(키)` 로 조회하며 한국어에 없는 키는 영어로 대체된다.
- `plugin.xml` 의 뷰 이름/명령 이름: `plugin.properties`, `plugin_ko/ja/zh.properties`(ISO-8859-1, `\uXXXX` 이스케이프) + MANIFEST 의 `Bundle-Localization: plugin`.
- Error Log 메시지와 트리 노드 이름(Lifecycle/Plugins/Modules, goal 이름)은 번역하지 않는다.
- 언어를 추가하려면 `messages_<언어코드>.properties` 와 `plugin_<언어코드>.properties` 를 추가한다(`MessagesTest`가 영어와 키가 일치하는지 검사).

### 13. 2단계 노드 고정 (해제됨)
- 한때 Lifecycle / Plugins / Modules 노드를 접히지 않게 고정했으나, 접을 수 없어 불편해 제거했다. 이제 2단계 노드도 클릭/더블클릭/키보드로 자유롭게 접고 펼 수 있다.
- `Collapse All`은 프로젝트와 2단계 노드는 펼친 채 3단계 이하만 접는다(`collapseToLevel2`). 저장된 펼침 상태 복원 시에도 접어 둔 2단계 노드는 접힌 채로 유지된다.

### 14. Add from Selection 자동 인식 / 삭제된 pom 정리
- 아이콘을 홈 대신 Maven 프로젝트 아이콘(`icons/add_project.png`)으로 변경.
- 선택 추적: `IResource`뿐 아니라 어댑터(`Adapters.adapt`)로 `IJavaProject` 등도 프로젝트로 변환(복수 선택). 변환 불가한 선택(콘솔 등)은 무시하고 이전 값을 유지.
- `PomScanner`: 루트 `pom.xml`이 있으면 그것만, 없으면 하위 폴더를 4단계까지 탐색(`target`, `bin`, `build`, `out`, `node_modules`, `src`, `WEB-INF`, 숨김 폴더 제외). 다른 후보의 `<modules>`에 포함되는 pom은 중복이므로 제외.
- 후보가 1개면 바로 등록, 2개 이상이면 체크 목록(`ListSelectionDialog`, 기본 전체 선택). 이미 등록된 pom은 후보에서 제외, 선택이 없으면 pom이 있는 워크스페이스 프로젝트를 고르게 함. 결과가 없으면 안내 대화상자.
- 삭제된 pom 정리(`pruneMissingPoms`): 뷰 활성화/새로고침/실행 목록 열 때/목록 항목 실행 시, 파일이 없어진 pom의 등록 프로젝트(트리)와 즐겨찾기·최근 실행 항목을 모두 제거.
- 즐겨찾기/최근 실행 로직을 `GoalHistory`로 분리. 최근 실행은 항상 최대 10개(저장된 값이 더 많아도 읽을 때 잘라냄).

### 15. 외부 실행 안정화 / 빌드 qualifier
- 외부 mvn 실행: pom 위치에서 상위로 거슬러 올라가며 `mvnw`(Windows는 `mvnw.cmd`)를 찾아 있으면 우선 사용. 없으면 기존처럼 preference/PATH의 mvn(Windows는 `mvn.cmd`).
- 툴바 **Stop** 버튼: 실행 중인 외부 mvn 프로세스(자식 포함)를 중단. 같은 pom+goal이 이미 실행 중이면 새로 시작하지 않고 안내만 출력. 같은 이름의 콘솔은 비우고 재사용.
- 로그인 셸 PATH 조회에 5초 제한을 두고 실패/타임아웃은 Error Log에 경고로 기록. Windows는 조회하지 않음.
- `build.sh`: 빌드마다 `Bundle-Version`의 qualifier를 타임스탬프로 치환(`QUALIFIER` 환경변수로 지정 가능). `--install`은 `dropins`의 기존 `com.kcube.mavenview*`를 먼저 삭제해 중복 dropin 문제를 방지.

### 16. pom 변경 자동 반영
- `PomWatcher`: 파싱 시점의 pom 지문(경로+수정 시각+크기, 하위 모듈 pom 포함)을 기록하고(각 파일을 읽기 직전의 상태를 써서 파싱하는 동안 저장된 변경도 찾는다), 현재 파일 상태와 달라진 프로젝트를 알려준다.
- 뷰가 보이는 동안 2초마다 확인해 바뀐 프로젝트만 다시 파싱한다. 갱신 전후로 펼침 상태를 유지한다(`reparseKeepingExpansion`). Refresh 버튼도 같은 경로를 쓰므로 펼침 상태가 유지된다.

### 17. MavenGoalsView 분리
- `SelectionTracker`(views): 다른 파트의 선택 추적(Add from Selection용).
- `PomDropSupport`(views): Finder/Project Explorer 드래그 앤 드롭 설정.
- `PomRegistryStore`(services): 등록 pom 목록의 preference 저장/복원.
- `ViewPreferences`(services): 실행 방식, 마지막 실행 옵션의 preference 저장/복원과 즐겨찾기/최근 실행(`HistoryStore` 파일) 저장/복원. `PluginLog`(services): Error Log 기록.
- `ViewToolbar`(views): 툴바 버튼/체크박스 정의(동작은 `Handler`로 뷰에 위임). `MavenProjectUpdater`: Update Maven Project. `PomAdder`: Add POM File / Add from Selection 대화상자 흐름.
- 결과적으로 `MavenGoalsView`는 약 1,040줄(트리 구성, 필터, 실행, 즐겨찾기 메뉴 중심).

### 18. execution 라벨을 mvn 명령행 형태로 통일
- 트리의 execution 노드를 `id:goal`(예: `js:run`) 대신 터미널에서 치는 `접두사:goal@executionId`(예: `antrun:run@js`)로 표시. id가 없으면 `antrun:run`.
- 접두사는 `MavenPomParser.pluginPrefix`가 artifactId에서 구한다: `maven-X-plugin`, `X-maven-plugin`은 `X`, 그 외는 artifactId 그대로.
- 히스토리·즐겨찾기 라벨(`GoalLabels.shorten`)도 같은 규칙을 써서 트리와 모양이 어긋나지 않게 함(기존 `antrun › js:run` 형태 폐지).
- 실행 문자열(`group:artifact:goal@id`)은 그대로이며 표시 이름만 바뀐다. 노드 이름이 바뀌므로 저장된 execution 노드의 펼침 상태는 한 번 초기화된다.

### 19. pom 열기 / 여러 goal 실행 / 설정 페이지
- **열기 메뉴**(`PomOpener`): pom.xml은 워크스페이스 파일이면 그 파일로, 아니면 외부 파일로 연다. `PomLocator`가 StAX로 `<plugin>`/`<execution>` 줄 번호를 찾고, m2e POM 편집기는 소스 페이지를 앞으로 꺼내 이동한다. packaging 때문에 표시된 플러그인처럼 선언이 없으면 파일만 연다. 터미널은 macOS `Terminal`, Windows `cmd`, Linux `x-terminal-emulator`.
- **여러 goal 실행**(`GoalBatch`): 선택한 goal을 pom별로 트리 순서대로 이어 붙여 한 번에 실행하고, 합쳐진 명령이 최근 실행에 남는다. pom이 둘 이상이면 확인 후 동시에 실행한다(순서 보장 없음).
- **설정 페이지**(`MavenGoalsPreferencePage`, `MavenSettings`): `maven.executable`, `maven.javaHome`(외부 mvn 전용), `maven.useWrapper`(기본 true), `maven.defaultArgs`(외부/내장 공통). 기본 인자는 실행 직전에 붙이므로 즐겨찾기/최근 실행 항목에는 저장되지 않는다.

### 20. 디버그 실행 / 즐겨찾기 편집 / 콘솔 개선
- **디버그**(`MavenDebug`): JVM마다 포트를 열고 붙는 대신, Eclipse가 Remote Java Application의 Socket Listen(`connectionLimit=0`)으로 기다리고 JVM들이 `server=n`으로 접속해 온다. 외부 mvn은 `MAVEN_OPTS`로, 테스트와 Spring Boot는 `maven.surefire.debug`, `maven.failsafe.debug`, `spring-boot.run.jvmArguments`로 인자를 넘긴다. 내장 Maven 자신은 debug 모드 런치가 연결하고, 이 세션은 포크된 JVM만 맡는다. 빌드가 끝나면 세션을 닫는다. 소스는 워크스페이스의 모든 Java 프로젝트에서 찾는다.
- **즐겨찾기 이름**(`GoalHistory.names`, `FavoriteDialog`): 기존 `favoriteGoals` 형식은 그대로 두고 이름만 `favoriteNames`에 "항목 TAB 이름"으로 따로 저장해 이전 버전과 호환된다.
- **콘솔**(`BuildLog`, `BuildConsole`): 줄 종류별 스트림에 색을 주고 `IPatternMatchListener`로 컴파일 오류에 링크를 건다. 편집기는 views 쪽 일이라 뷰가 `setSourceOpener`로 등록한다. 완료 알림은 `NotificationPopup`(10초 이상, `maven.notifyWhenDone`).

### 21. 모듈을 루트에서 실행 / Effective POM 표시
- **모듈 실행**(`ModuleRun`): 루트 pom에 대한 `<phase> -pl <상대 경로> -am` 항목을 만들어 일반 실행과 같은 길(`runEntry`)로 보낸다. 그래서 최근 실행과 즐겨찾기에도 그대로 쓸 수 있다. `-pl`은 하위 모듈을 포함하지 않으므로 하위 모듈을 가진 모듈은 그 하위 모듈들도 나열한다.
- **Effective POM**(`EffectivePom`): m2e의 `IMaven.readProject`로 읽은 플러그인을 pom.xml에 선언된 플러그인 뒤에 합친다. 파서는 `PluginSource`로만 알고 있어 단위 테스트에 m2e가 필요 없다. 실패하면 선언된 플러그인만 보여 주고 "Plugins" 노드의 인자에 이유를 남긴다. 설정을 빠르게 바꿔도 마지막 설정이 남도록 파싱은 한 번에 하나씩 하고, 설정은 잠금을 얻은 뒤 읽는다.
- `PomRegistry.parse(File)`는 Eclipse 설정을 읽지 않는다. 단위 테스트가 OSGi 없이도 돌아야 하기 때문이다.

### 22. 빌드 상태 표시 / 프로파일 체크 / 이어서 실행
- **빌드 상태**(`BuildStatus`): 외부 mvn과 내장 Maven이 시작과 끝을 알리고, 라벨 프로바이더가 goal, 즐겨찾기, 프로젝트 노드에 표시한다. 키는 실행 항목("pom경로 TAB goal")이라 프로파일 등이 붙은 실제 명령(`Run.command`)과 다를 수 있다. Eclipse를 재시작하면 사라진다.
- **내장 Maven의 Stop/알림**: `EmbeddedMvnJob`이 런치가 끝날 때까지 추적한다. 콘솔의 Terminate 버튼으로 끝낸 빌드(종료 코드 143)는 실패가 아니라 취소로 본다.
- **프로파일**(`ProfileSelection`): 체크 상태는 플러그인 state 폴더의 `profiles.properties`에 pom별로 저장한다. 실행 직전에 `-P`로 붙이므로 즐겨찾기/최근 실행 항목에는 저장되지 않는다. 상위 프로젝트에서 체크한 것은 모듈에도 적용하고, 명령에 `-P`가 이미 있으면 붙이지 않는다.
- **이어서 실행**(`ResumeHint`): 실패 로그의 `mvn <args> -rf :module` 안내를 읽는다. 첫 모듈에서 실패하면 Maven이 안내를 출력하지 않으므로, 이어서 실행한 빌드가 같은 모듈에서 또 실패하면 명령에 있던 `-rf` 값을 그대로 쓴다.

### 23. 테스트 결과·단일 테스트 / 순차 실행 / 즐겨찾기 단축키·교환 / 명령 복사
- **테스트 결과를 JUnit 뷰로 열기**: `TestReports`가 프로젝트와 하위 모듈의 `target/surefire-reports`, `target/failsafe-reports`에서 `TEST-*.xml`을 모아 파일 하나로 합치고, `TestResults`가 `JUnitCore.importTestRunSession`으로 연다. JUnit 뷰는 모르는 요소가 있으면 파일을 거부하므로 필요한 요소만 옮겨 쓴다. 이번 세션에 실행한 빌드가 있으면 그 빌드 이후의 결과만 연다. 결과가 모두 한 모듈의 것이고 그 모듈이 workspace 프로젝트일 때만 테스트를 더블클릭해 소스로 갈 수 있다(JUnit 뷰는 실행 하나에 프로젝트 하나만 연결한다). 설정(기본 꺼짐)을 켜면 테스트를 실행한 빌드가 끝날 때 자동으로 연다.
- **편집기의 테스트 실행**(`Alt+Shift+F10`, Java 편집기 우클릭): `EditorTest`가 커서 위치의 테스트 메서드(없으면 클래스)를 찾고 `TestSelector`가 `test -Dtest=클래스#메서드`를 만든다. 등록된 멀티 모듈의 모듈이면 `ModuleRun`으로 루트에서 `-pl ... -am`과 함께 실행하고, 다른 모듈에 그 테스트가 없어도 실패하지 않게 `-Dsurefire.failIfNoSpecifiedTests=false`(Surefire 3 이전은 `-DfailIfNoTests=false`)를 붙인다.
- **순차 실행**: 여러 프로젝트의 goal을 함께 실행하면 "순서대로 / 동시에 / 취소"를 묻는다. `BuildOrder`가 pom의 parent·dependency로 순서를 정하고 `BuildQueue`가 하나씩 실행하며, 실패하거나 Stop을 누르면 나머지는 실행하지 않는다. `dependencyManagement`와 플러그인 의존성은 순서를 정할 때 보지 않는다.
- **즐겨찾기 번호**(`Alt+Shift+1~9`): 번호는 즐겨찾기를 추가한 순서이고, 트리와 별 메뉴에 표시된다. 우클릭의 "단축키 번호"로 자리를 옮긴다.
- **mvn 명령 복사**: `ShellCommand`가 체크한 프로파일과 기본 인자까지 붙인 명령을 만든다. Windows에서는 cmd와 PowerShell 양쪽에서 쓸 수 있게 따옴표를 붙인다.
- **즐겨찾기 내보내기/가져오기**(뷰 메뉴): `FavoritesFile`. TAB으로 구분한 UTF-8 텍스트이고, 가져올 때 pom 경로 → 등록된 프로젝트의 `groupId:artifactId` 순으로 찾는다. 파일에 pom.xml의 절대 경로가 들어간다.
- **내장 Maven에도 `JAVA_HOME` 적용**: 런치는 Installed JREs에 있는 JRE만 쓸 수 있으므로, `EmbeddedJre`가 같은 폴더의 JRE를 찾고 없으면 `Maven Goals (폴더 이름)`으로 등록한다.
- **내장 Maven 동시 시작**: m2e의 런치 델리게이트는 준비 상태를 공유 객체에 담아 동시에 시작하면 실패한다. 그래서 `EmbeddedMvnJob`은 런치 시작만 잠금으로 하나씩 하고, 빌드는 함께 돌아간다.

### 24. 성능
- **콘솔 로그 상한**: 외부 mvn 콘솔은 500만 자를 넘으면 앞부분을 지우고 최근 400만 자 정도만 남긴다(`setWaterMarks`).
- **빌드 후 새로고침**(`WorkspaceRefresh`): 부모 프로젝트를 새로고침할 때 따로 열려 있는 모듈 프로젝트의 폴더는 건너뛴다. 모듈을 새로고침하면 Eclipse가 부모 쪽 폴더(alias)에도 변경을 반영한다. 부모가 처음 알게 된 폴더는 전부 읽는다.
- **라벨만 갱신**: 빌드 상태나 프로파일 체크가 바뀌면 `viewer.refresh()` 대신 `updateLabels`로 글자가 달라진 항목만 다시 그린다(비용의 대부분이 SWT 항목의 글자 쓰기라, 전체 라벨 갱신은 `refresh()`보다 빠르지 않다). 노드가 늘거나 줄 때만 `refresh()`를 쓴다.
- **실행 순서 계산**: 여러 프로젝트를 실행할 때 `BuildOrder.sort`는 모듈 pom을 모두 읽으므로 Job에서 하고, 끝나면 확인 창을 띄운다.
- **트리 펼치기**: `MavenGoalLabelProvider.update`는 글자는 그대로이고 색만 바뀔 때만 `super.update`를 부른다. macOS에서는 항목을 만드는 도중에 부르면 그때마다 트리 전체를 다시 읽어 화면이 멈춘다.
- **Effective POM 캐시**(`EffectivePomCache`): 모듈 pom 하나를 고치면 그 프로젝트의 모든 모듈을 다시 파싱하지만, Effective POM은 영향을 받는 pom만 다시 계산한다. pom 자신, `<relativePath>`로 이어지는 로컬 부모 pom, `settings.xml`, 상위 폴더들의 `.mvn`이 그대로일 때만 캐시를 쓴다. 파일로 변화를 알 수 없는 경우(저장소의 SNAPSHOT 부모, 파일 유무로 켜지는 프로파일, workspace에서 찾은 다른 위치의 부모)와 실패한 결과는 캐시하지 않는다. 새로고침을 누르면 캐시를 비운다.
- **로그인 셸 PATH**: 외부 mvn을 쓰면 뷰를 열 때 백그라운드에서 미리 읽어(`prefetchLoginShellPath`) 첫 빌드가 기다리지 않게 한다. 미리 읽기의 실패는 기억하지 않고, 빌드할 때 읽지 못하면 5분 동안 다시 시도하지 않는다. 그동안은 흔히 쓰이는 설치 경로에서 mvn을 찾는다.

## 현재 Require-Bundle 의존성

```
org.eclipse.ui
org.eclipse.core.runtime
org.eclipse.core.resources
org.eclipse.jface
org.eclipse.ui.ide
org.eclipse.ui.workbench.texteditor (편집기 줄 이동)
org.eclipse.text
org.eclipse.jface.text       (편집기의 커서 위치)
org.eclipse.core.filesystem
org.eclipse.jface.notifications (빌드 완료 알림)
org.eclipse.jdt.core, org.eclipse.jdt.launching (디버그 세션, 편집기의 테스트 찾기, 내장 Maven의 JRE)
org.eclipse.jdt.junit.core  (JUnit 뷰로 테스트 결과 열기)
org.eclipse.ui.console
org.eclipse.debug.core
org.eclipse.m2e.launching   (내장 Maven 런치, m2e.actions 패키지는 m2e 내부 API 표시(x-internal)라 향후 버전 변경 시 깨질 수 있음)
org.eclipse.m2e.core, org.eclipse.m2e.maven.runtime (Effective POM)
org.eclipse.m2e.core.ui     (Update Maven Project)
```

즉, **m2e(Maven Integration for Eclipse)가 설치된 Eclipse**가 전제 조건이다(외부 mvn 모드만 쓰더라도 번들 의존성 자체는 걸려 있음).

## 배포 시 주의 (중복 dropin 문제)
- `dropins/` 아래에 같은 번들이 **두 군데**(예: `dropins/com.kcube.mavenview_1.0.0.jar` 와 `dropins/com.kcube.mavenview/eclipse/plugins/...jar`) 있으면 Eclipse는 둘 중 하나만 로드하므로 새로 배포한 jar가 무시될 수 있다. 버전이 `1.0.0`으로 고정돼 있던 때에는 실제로 오래된 쪽이 로드됐다. 지금은 릴리스마다 버전을 올리지만, 그래도 하나만 남긴다.
- 실제 사례: Run 버튼이 몇 차례 재빌드/재시작에도 나타나지 않았는데, 코드·아이콘 문제가 아니라 `bundles.info`가 가리키는 12:17 빌드의 옛 jar가 계속 로드되고 있었음. 옛 폴더를 `dropins` 밖으로 치우자 즉시 해결됨.
- 확인 방법: `configuration/org.eclipse.equinox.simpleconfigurator/bundles.info`에서 `com.kcube.mavenview` 경로를 확인하고, 해당 jar 안의 클래스에 방금 추가한 문자열이 있는지 `grep -a`로 확인. 항상 **jar 파일 하나만** `dropins/` 바로 아래에 둘 것.

- **p2 설치본과의 충돌**: Help > Install New Software(업데이트 사이트)로 설치한 feature(`com.kcube.mavenview.feature`)가 있는 Eclipse에 `dropins` jar를 넣으면, 같은 번들 ID가 충돌해 새 jar가 무시되거나 뷰가 사라진다. 이때 `plugins/`의 jar를 직접 지우거나 옮기면 p2 프로필과 어긋나 뷰가 깨진다. **Installation Details > Installed Software에서 해당 feature를 Uninstall**한 뒤 재시작하고, `dropins` 방식 하나만 쓸 것.

## 알려진 제한사항 / 참고
- `org.eclipse.m2e.actions.MavenLaunchConstants`는 m2e 내부(`x-internal`) API라, m2e 버전이 바뀌면 호환이 깨질 가능성이 있다.
- (버튼 숨김 상태) "Add from Selection"은 워크스페이스 리소스(Project Explorer 등) 선택만 추적하며, Finder 같은 외부 앱의 선택은 추적하지 않는다.
- Update Maven Project는 워크스페이스에 이미 임포트된 프로젝트에만 동작하며, 파일 다이얼로그/드래그로 등록한 워크스페이스 밖의 pom.xml에는 적용되지 않는다.

## 빌드 방법 (Tycho / p2 업데이트 사이트)

```bash
mvn clean verify
```

Maven 3.9+ 와 JDK 17+ 가 필요하다. 결과물은 `com.kcube.mavenview.update-site/target/` 에 생성된다.
- `repository/` — p2 리포지토리 (웹에 그대로 호스팅하면 Marketplace 등록용 업데이트 사이트 URL이 된다)
- `com.kcube.mavenview.update-site-<버전>.zip` — Help > Install New Software > Add > Archive 로 설치 테스트 가능

## 빌드 방법 (스크립트)

```bash
./build.sh             # dist/com.kcube.mavenview_<버전>.jar 생성
./build.sh --install   # 빌드 후 ECLIPSE_HOME 의 dropins 에 설치
./build.sh --test      # 단위 테스트 실행
```

`ECLIPSE_HOME`(…/Eclipse.app/Contents/Eclipse)과 `JAVA_HOME`(JDK 17+)은 생략 시 자동 탐지한다. Eclipse는 `/Applications`, `~/Applications`, `~/eclipse/*/`에서 m2e가 들어 있는 것 중 가장 최신 버전을 쓴다. 단, `--install`은 Eclipse가 여러 개면 목록만 보여 주고 멈추므로 `ECLIPSE_HOME`으로 설치할 곳을 지정한다.

## 빌드 방법 (수동)
Eclipse 대상 버전의 plugins jar를 클래스패스로 지정해 Java 17로 컴파일한 뒤 jar로 묶는다.

```bash
P=/Applications/<Eclipse>.app/Contents/Eclipse/plugins
CP=$(find $P -name "*.jar" -size +0 | tr '\n' ':')
cd com.kcube.mavenview
javac --release 17 -encoding UTF-8 -cp "$CP" -d out $(find src -name "*.java")
cp -r plugin.xml plugin*.properties icons out/
cp src/com/kcube/mavenview/*.properties out/com/kcube/mavenview/   # 화면 문자열
mkdir -p ../dist
jar --create --file ../dist/com.kcube.mavenview_<버전>.jar --manifest META-INF/MANIFEST.MF -C out com -C out icons -C out plugin.xml \
  $(cd out && for f in plugin*.properties; do echo "-C out $f"; done)
```
