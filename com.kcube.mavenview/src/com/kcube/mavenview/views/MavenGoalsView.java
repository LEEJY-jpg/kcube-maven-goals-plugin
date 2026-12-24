package com.kcube.mavenview.views;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.IJobChangeEvent;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.core.runtime.jobs.JobChangeAdapter;
import org.eclipse.jdt.core.JavaModelException;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.IMenuManager;
import org.eclipse.jface.action.MenuManager;
import org.eclipse.jface.action.Separator;
import org.eclipse.jface.viewers.AbstractTreeViewer;
import org.eclipse.jface.viewers.ColumnViewerToolTipSupport;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.ITreeContentProvider;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.viewers.TreeViewer;
import org.eclipse.jface.viewers.Viewer;
import org.eclipse.jface.viewers.ViewerFilter;
import org.eclipse.jface.window.Window;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.events.KeyAdapter;
import org.eclipse.swt.events.KeyEvent;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.dnd.DropTarget;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.TreeItem;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IMemento;
import org.eclipse.ui.IViewSite;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.dialogs.PreferencesUtil;
import org.eclipse.ui.menus.CommandContributionItem;
import org.eclipse.ui.menus.CommandContributionItemParameter;
import org.eclipse.ui.part.ViewPart;
import org.eclipse.ui.plugin.AbstractUIPlugin;

import com.kcube.mavenview.handlers.FavoriteNumbers;
import com.kcube.mavenview.model.MavenGoal;
import com.kcube.mavenview.Messages;
import com.kcube.mavenview.services.BuildConsole;
import com.kcube.mavenview.services.BuildOrder;
import com.kcube.mavenview.services.BuildQueue;
import com.kcube.mavenview.services.BuildStatus;
import com.kcube.mavenview.services.FavoritesFile;
import com.kcube.mavenview.services.GoalBatch;
import com.kcube.mavenview.services.GoalFilter;
import com.kcube.mavenview.services.GoalHistory;
import com.kcube.mavenview.services.GoalLabels;
import com.kcube.mavenview.services.MavenExecutor;
import com.kcube.mavenview.services.MavenPomParser;
import com.kcube.mavenview.services.ModuleRun;
import com.kcube.mavenview.services.PluginLog;
import com.kcube.mavenview.services.PomRegistry;
import com.kcube.mavenview.services.ProfileSelection;
import com.kcube.mavenview.services.ResumeHint;
import com.kcube.mavenview.services.ViewPreferences;
import com.kcube.mavenview.services.RunOptions;
import com.kcube.mavenview.services.ShellCommand;
import com.kcube.mavenview.services.TestResults;
import com.kcube.mavenview.services.TestSelector;

/**
 * Maven lifecycle phase/plugin goal을 트리로 보여주는 뷰 본체.
 * <p>
 * Eclipse의 "Ant" 뷰와 비슷하게, 사용자가 등록한 여러 pom.xml이 각각 트리의 최상위 노드가 되고 그 아래 Lifecycle/Plugins 하위 트리가 매달린다. 노드를 더블클릭하면
 * {@link MavenExecutor}를 통해 외부 mvn 또는 Eclipse 내장 Maven으로 실행한다. 등록된 pom.xml 목록과 실행 방식(외부/내장) 선택은 workspace preference에
 * 저장되어 Eclipse를 재시작해도 유지된다.
 */
public final class MavenGoalsView extends ViewPart
{
	public static final String ID = "com.kcube.mavenview.views.mavenGoals";
	private static final String RUN_LAST_COMMAND = "com.kcube.mavenview.commands.runLast";
	private static final String MEMENTO_TREE = "tree";
	private static final String MEMENTO_EXPANDED = "expanded";
	private static final String MEMENTO_PATH = "path";
	private static final String MEMENTO_FILTER = "filter";
	private static final String MEMENTO_FAVORITES_COLLAPSED = "favoritesCollapsed";
	/** 트리 기본 펼침 깊이: 프로젝트 루트(1) → Lifecycle/Plugins(2)까지 보이도록 펼친다. */
	private static final int TOP_LEVEL_EXPAND_DEPTH = 2;

	private TreeViewer viewer;
	private MavenGoalLabelProvider labels;
	/** 검색창 입력값(소문자, 앞뒤 공백 제거). 비어 있으면 필터 없이 전체를 보여준다. */
	private String filterText = "";
	/** 검색 입력 후 이 시간(ms) 동안 추가 입력이 없을 때 한 번만 필터를 적용한다(디바운스). */
	private static final int FILTER_DELAY_MS = 200;
	/** 필터 결과가 이 개수 이하일 때만 자동으로 전부 펼친다. */
	private static final int MAX_AUTO_EXPAND_NODES = 1000;
	/** 결과가 많을 때 펼치는 깊이: 프로젝트(1) → Lifecycle/Plugins(2) → 개별 플러그인(3). */
	private static final int PLUGIN_EXPAND_DEPTH = 3;
	/** 현재 검색어 기준으로 트리에 보여줄 노드 집합(identity). null이면 다시 계산해야 한다는 뜻. */
	private Set<MavenGoal> visibleNodes;
	/** 검색어에 맞는 노드를 계산하는 로직. */
	private final GoalFilter goalFilter = new GoalFilter();
	/** 예약돼 있는(아직 실행 전인) 필터 적용 작업. 새 입력이 오면 취소하고 다시 예약한다. */
	private Runnable pendingFilter;
	/** 예약돼 있는(아직 실행 전인) 사라진 pom 정리 작업. 연속 포커스를 하나로 합치려고 지연 실행한다. */
	private Runnable pendingPrune;
	/** 사라진 pom 정리를 실행할 때까지 기다리는 지연(ms). 연속 포커스를 하나로 합친다. */
	private static final int PRUNE_DELAY_MS = 500;
	/** 여러 프로젝트 실행 확인 창에 나열할 최대 항목 수. */
	private static final int MAX_CONFIRM_LINES = 10;
	/** true면 외부 mvn 프로세스로, false면 Eclipse 내장 Maven(m2e)으로 goal을 실행한다. 툴바 체크박스와 연동. */
	private boolean useExternalMvn;
	/** 즐겨찾기와 최근 실행 목록. */
	private final GoalHistory history = new GoalHistory();
	/** Profiles 노드에서 체크한 프로파일. */
	private ProfileSelection profiles;
	/** 마지막 마우스 클릭이 프로파일의 체크박스 글자 위였는지. 그 클릭이 이미 체크를 바꿨으므로 더블클릭으로 다시 바꾸지 않는다. */
	private boolean profileBoxClicked;

	/** 등록된 pom.xml들의 모델(파싱된 트리, 변경 감시, 저장). */
	private final PomRegistry registry = new PomRegistry();

	/** 빌드 상태 변경 알림을 받는 리스너(해제할 때 같은 객체가 필요하다). */
	private final Runnable buildListener = this::showBuildStatus;

	/** pom 파싱 Job들이 겹치지 않게 하는 잠금(요청한 순서대로). */
	private final ReentrantLock parseLock = new ReentrantLock(true);

	private static final int POM_WATCH_INTERVAL_MS = 2000;

	private Runnable pomWatchTask;
	/** 백그라운드 pom 변경 점검이 진행 중인지(중복 점검 방지). UI 스레드에서만 읽고 쓴다. */
	private boolean pomCheckRunning;
	/** 선택한 프로젝트들의 실행 순서를 정하는 중인지(확인 창이 두 번 뜨는 것 방지). UI 스레드에서만 읽고 쓴다. */
	private boolean sortingEntries;
	/** pom.xml 드롭을 받기 위한 드롭 대상. 뷰 종료 시 네이티브 핸들을 해제한다. */
	private DropTarget dropTarget;
	/** 뷰를 다시 열 때 복원할 저장 상태(펼침/검색어). 없으면 null. */
	private IMemento savedState;
	/** 저장된 상태를 복원했는지. 백그라운드 파싱이 끝나기 전에는 트리가 비어 있어 지금 상태를 저장하면 펼침 정보를 잃는다. */
	private boolean stateRestored;
	/** 저장된 pom을 다 읽은 뒤에 할 일. 단축키로 뷰를 막 연 경우처럼 등록된 프로젝트를 알아야 하는 동작을 미룬다. */
	private final List<Runnable> whenLoaded = new ArrayList<>();
	private Text filterBox;
	/** 툴바의 즐겨찾기(별) 버튼. 선택에 따라 아이콘이 바뀐다. */
	private Action favoritesAction;
	/** "Add from Selection"용으로 다른 파트의 선택을 추적한다. */
	private final SelectionTracker selectionTracker = new SelectionTracker(this);

	/** 이전 세션에서 저장한 뷰 상태(펼침 노드, 검색어)를 보관해 둔다. */
	@Override
	public void init(IViewSite site, IMemento memento) throws PartInitException
	{
		super.init(site, memento);
		savedState = memento;
	}

	/** 워크벤치가 종료되거나 뷰가 닫힐 때 트리의 펼침 상태와 검색어를 저장한다. */
	@Override
	public void saveState(IMemento memento)
	{
		if (viewer == null || viewer.getControl().isDisposed())
			return;
		if (!stateRestored)
		{
			// 아직 로딩 중(트리가 비어 있음)에 종료/닫기가 되면 이전에 저장돼 있던 상태를 그대로 넘겨준다.
			if (savedState != null)
				memento.putMemento(savedState);
			return;
		}
		IMemento tree = memento.createChild(MEMENTO_TREE);
		tree.putString(MEMENTO_FILTER, filterBox.getText());
		tree.putBoolean(MEMENTO_FAVORITES_COLLAPSED,
			!history.favorites().isEmpty() && !viewer.getExpandedState(FavoriteNode.Folder.INSTANCE));
		for (String path : TreeExpansion.expandedPaths(viewer))
			tree.createChild(MEMENTO_EXPANDED).putString(MEMENTO_PATH, path);
	}

	/** 저장된 상태가 있으면 검색어와 펼침 상태를 복원한다. 없으면 기본 펼침 상태를 유지한다. */
	private void restoreState()
	{
		IMemento tree = savedState == null ? null : savedState.getChild(MEMENTO_TREE);
		savedState = null;
		stateRestored = true;
		if (tree == null)
			return;
		String filter = tree.getString(MEMENTO_FILTER);
		if (filter != null && !filter.isBlank())
		{
			filterBox.setText(filter);
			if (pendingFilter != null)
				filterBox.getDisplay().timerExec(-1, pendingFilter);
			pendingFilter = null;
			applyFilter(filter);
		}
		Set<String> wanted = new HashSet<>();
		for (IMemento e : tree.getChildren(MEMENTO_EXPANDED))
		{
			String path = e.getString(MEMENTO_PATH);
			if (path != null)
				wanted.add(path);
		}
		List<MavenGoal> toExpand = TreeExpansion.find(registry.roots(), wanted);
		viewer.getControl().setRedraw(false);
		try
		{
			viewer.collapseAll();
			setExpanded(toExpand, !Boolean.TRUE.equals(tree.getBoolean(MEMENTO_FAVORITES_COLLAPSED)));
		}
		finally
		{
			viewer.getControl().setRedraw(true);
		}
	}

	/** 주어진 노드들을 펼친다. 즐겨찾기 폴더는 경로 목록에 없으므로 펼침 여부를 따로 받는다. */
	private void setExpanded(List<MavenGoal> nodes, boolean favoritesExpanded)
	{
		List<Object> elements = new ArrayList<>(nodes);
		if (favoritesExpanded)
		{
			elements.add(FavoriteNode.Folder.INSTANCE);
			history.favorites().stream().map(GoalHistory::pomOf).distinct().map(FavoriteNode.Group::new)
				.forEach(elements::add);
		}
		viewer.setExpandedElements(elements.toArray());
	}

	/** 뷰의 UI를 구성한다. 검색창과 트리를 만들고, 콘텐츠/라벨 프로바이더·필터·드래그앤드롭·툴바를 설정한 뒤 저장된 pom.xml 목록을 불러온다. */
	@Override
	public void createPartControl(Composite parent)
	{
		// 위: 검색창, 아래: 트리.
		GridLayout rootLayout = new GridLayout(1, false);
		rootLayout.marginWidth = 0;
		rootLayout.marginHeight = 0;
		rootLayout.verticalSpacing = 0;
		parent.setLayout(rootLayout);
		filterBox = new Text(parent, SWT.SEARCH | SWT.ICON_SEARCH | SWT.ICON_CANCEL);
		filterBox.setMessage(Messages.get("filter.message"));
		filterBox.setToolTipText(Messages.get("filter.tooltip"));
		filterBox.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

		viewer = new TreeViewer(parent);
		viewer.getControl().setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		// 키보드: DEL=X(삭제) 버튼과 동일, Enter=더블클릭과 동일, F5=새로고침, Ctrl/Cmd+F=검색창 포커스, Space=프로파일 체크.
		viewer.getControl().addKeyListener(new KeyAdapter()
		{
			@Override
			public void keyPressed(KeyEvent e)
			{
				if (e.keyCode == SWT.DEL)
				{
					removeSelected();
				}
				else if (e.keyCode == SWT.CR || e.keyCode == SWT.KEYPAD_CR)
				{
					activateSelected();
				}
				else if (e.character == ' ')
				{
					toggleProfiles(selectedProfiles());
				}
				else if (e.keyCode == SWT.F5)
				{
					refreshAll();
				}
				else if ((e.stateMask & SWT.MOD1) != 0 && e.keyCode == 'f')
				{
					filterBox.setFocus();
					filterBox.selectAll();
				}
			}
		});
		// 트리 데이터는 뷰가 직접 들고 있지 않고 registry(최상위) + 각 MavenGoal 의 children(하위)에서 가져온다.
		viewer.setContentProvider(new ITreeContentProvider()
		{
			/** 최상위 PROJECT 노드들을 이름순으로 반환한다. */
			@Override
			public Object[] getElements(Object input)
			{
				// 즐겨찾기가 있으면 즐겨찾기 폴더를 항상 맨 위에 두고, 그 아래에 PROJECT 노드들을 이름순으로 보여준다.
				List<Object> elements = new ArrayList<>();
				if (!history.favorites().isEmpty())
					elements.add(FavoriteNode.Folder.INSTANCE);
				registry.roots().stream()
					.sorted(Comparator.comparing(MavenGoal::getName, String.CASE_INSENSITIVE_ORDER))
					.forEach(elements::add);
				return elements.toArray();
			}

			/** 노드의 자식(Lifecycle/Plugins/goal 등) 목록을 반환한다. */
			@Override
			public Object[] getChildren(Object parent)
			{
				if (parent == FavoriteNode.Folder.INSTANCE)
					return history.favorites().stream().map(GoalHistory::pomOf).distinct()
						.map(FavoriteNode.Group::new).toArray();
				if (parent instanceof FavoriteNode.Group group)
					return history.favorites().stream().filter(e -> GoalHistory.pomOf(e).equals(group.pom()))
						.map(FavoriteNode::new).toArray();
				if (parent instanceof MavenGoal g)
					return MavenPomParser.children(g).toArray();
				return new Object[0];
			}

			/** 노드의 부모를 반환한다. */
			@Override
			public Object getParent(Object element)
			{
				if (element instanceof FavoriteNode f)
					return new FavoriteNode.Group(GoalHistory.pomOf(f.entry()));
				if (element instanceof FavoriteNode.Group)
					return FavoriteNode.Folder.INSTANCE;
				return element instanceof MavenGoal g ? g.getParent() : null;
			}

			/** 노드가 자식을 갖고 있는지 반환한다. */
			@Override
			public boolean hasChildren(Object element)
			{
				if (element == FavoriteNode.Folder.INSTANCE)
					return !history.favorites().isEmpty();
				if (element instanceof FavoriteNode.Group)
					return true;
				return element instanceof MavenGoal g && !MavenPomParser.children(g).isEmpty();
			}

			/** 해제할 리소스가 없어 아무 동작도 하지 않는다. */
			@Override
			public void dispose()
			{
			}

			/** 입력값을 쓰지 않으므로 아무 동작도 하지 않는다. */
			@Override
			public void inputChanged(Viewer viewer, Object oldInput, Object newInput)
			{
			}
		});
		profiles = ViewPreferences.loadProfiles();
		labels = new MavenGoalLabelProvider(this::isFavorite, this::projectLabel, history::nameOf, history::numberOf, this::buildOf, profiles);
		viewer.setLabelProvider(labels);
		BuildStatus.addListener(buildListener);
		ColumnViewerToolTipSupport.enableFor(viewer);
		viewer.addDoubleClickListener(e -> {
			if (!profileBoxClicked)
				activateSelected();
		});
		viewer.getControl().addListener(SWT.MouseDown, e -> {
			TreeItem item = e.button == 1 ? viewer.getTree().getItem(new Point(e.x, e.y)) : null;
			profileBoxClicked = item != null
				&& item.getData() instanceof MavenGoal g
				&& g.getType() == MavenGoal.Type.PROFILE
				&& isOnCheckBox(item, e.x);
			// 더블클릭의 두 번째 누름(count 2)은 무시해 한 번만 바뀌게 한다.
			if (profileBoxClicked && e.count == 1)
				toggleProfiles(List.of((MavenGoal) item.getData()));
		});
		viewer.addFilter(new ViewerFilter()
		{
			/** 검색어가 비어 있으면 모두 통과시키고, 아니면 검색어와 일치하는 노드(와 그 경로)만 통과시킨다. */
			@Override
			public boolean select(Viewer v, Object parentElement, Object element)
			{
				if (filterText.isEmpty())
					return true;
				if (element == FavoriteNode.Folder.INSTANCE)
					return history.favorites().stream().anyMatch(MavenGoalsView.this::matchesFilter);
				if (element instanceof FavoriteNode.Group g)
					return history.favorites().stream()
						.anyMatch(e -> GoalHistory.pomOf(e).equals(g.pom()) && matchesFilter(e));
				if (element instanceof FavoriteNode f)
					return matchesFilter(f.entry());
				return visibleNodes().contains(element);
			}
		});
		filterBox.addModifyListener(e -> scheduleFilter(filterBox));
		filterBox.addListener(SWT.KeyDown, e -> {
			if (e.keyCode == SWT.ESC)
				filterBox.setText("");
		});
		viewer.setInput(new Object()); // 콘텐츠 프로바이더가 입력값 자체는 쓰지 않으므로 더미 객체로 충분.
		hookDragAndDrop();

		// 체크박스를 실제로 그리기(createActions) 전에 저장된 값을 먼저 읽어와야 초기 상태가 맞는다.
		useExternalMvn = ViewPreferences.useExternalMvn();
		if (useExternalMvn)
			MavenExecutor.prefetchLoginShellPath();
		createActions();
		BuildConsole.setSourceOpener((file, line) -> PomOpener.openSource(getSite().getPage(), file, line));
		getSite().setSelectionProvider(viewer);
		viewer.addSelectionChangedListener(e -> updateFavoritesIcon());
		getSite().getWorkbenchWindow().getSelectionService().addSelectionListener(selectionTracker);

		loadGoalLists();
		hookContextMenu();
		// 저장된 pom 파싱은 Job에서 하고(UI를 막지 않도록), 끝나면 UI 스레드에서 트리 표시, 사라진 pom 정리, 상태 복원, 변경 감시 시작을 이어서 한다.
		parseAsync(registry.savedFiles(), false, () -> {
			viewer.refresh();
			viewer.expandToLevel(TOP_LEVEL_EXPAND_DEPTH);
			pruneMissingPoms();
			restoreState();
			startPomWatch();
			whenLoaded.forEach(Runnable::run);
			whenLoaded.clear();
		});
	}

	/**
	 * pom.xml들을 백그라운드 Job에서 파싱하고, 끝나면 UI 스레드에서 레지스트리에 반영한 뒤 {@code afterCommit}을 실행한다.
	 *
	 * @param reparse true면 그사이 등록이 해제된 프로젝트는 되살리지 않는다(새로고침/변경 감지용)
	 * @param afterCommit UI 스레드에서 반영 직후 호출(트리 갱신 등). 뷰가 이미 닫혔으면 호출하지 않는다.
	 */
	private void parseAsync(List<File> files, boolean reparse, Runnable afterCommit)
	{
		if (files.isEmpty())
		{
			afterCommit.run();
			return;
		}
		Display display = viewer.getControl().getDisplay();
		boolean effective = ViewPreferences.effectivePom();
		Job job = new Job("Parse pom.xml")
		{
			@Override
			protected IStatus run(IProgressMonitor monitor)
			{
				List<PomRegistry.Parsed> results;
				// 한 번에 하나씩 파싱한다. Effective POM 설정을 바꾼 직후 옛 설정의 느린 파싱이 뒤늦게 끝나 새 결과를 덮어쓰는 것을 막는다.
				parseLock.lock();
				try
				{
					// 설정은 잠금을 얻은 뒤에 읽어야 마지막 파싱이 최신 설정을 따른다.
					boolean inherited = ViewPreferences.effectivePom();
					results = files.stream().map(f -> PomRegistry.parse(f, inherited, monitor)).toList();
				}
				finally
				{
					parseLock.unlock();
				}
				if (!display.isDisposed())
				{
					display.asyncExec(() -> {
						if (viewer.getControl().isDisposed())
							return;
						visibleNodes = null;
						results.forEach(r -> registry.commit(r, reparse));
						afterCommit.run();
					});
				}
				return Status.OK_STATUS;
			}
		};
		// Effective POM은 부모 POM을 내려받느라 오래 걸릴 수 있으므로 Progress 뷰에 보여 준다.
		job.setSystem(!effective);
		job.schedule();
	}

	/** 뷰가 보이는 동안 2초마다 등록된 pom의 수정 여부를 확인해, 바뀐 프로젝트만 다시 파싱한다. */
	private void startPomWatch()
	{
		pomWatchTask = new Runnable()
		{
			@Override
			public void run()
			{
				if (viewer == null || viewer.getControl().isDisposed())
					return;
				try
				{
					if (getSite().getPage().isPartVisible(MavenGoalsView.this))
						checkChangedPoms();
				}
				catch (RuntimeException e)
				{
					PluginLog.log(IStatus.WARNING, "Failed to check pom changes", e);
				}
				viewer.getControl().getDisplay().timerExec(POM_WATCH_INTERVAL_MS, this);
			}
		};
		viewer.getControl().getDisplay().timerExec(POM_WATCH_INTERVAL_MS, pomWatchTask);
	}

	/**
	 * 파일 수정 여부 점검(프로젝트마다 pom 파일 상태를 읽는 I/O)은 백그라운드 Job에서 하고, 바뀐 프로젝트가 있을 때만 UI 스레드에서 다시 파싱한다.
	 * 이전 점검이 아직 끝나지 않았으면 건너뛴다.
	 */
	private void checkChangedPoms()
	{
		if (pomCheckRunning)
			return;
		Map<String, MavenGoal> snapshot = registry.snapshot();
		if (snapshot.isEmpty())
			return;
		pomCheckRunning = true;
		Display display = viewer.getControl().getDisplay();
		Job job = new Job("Check pom.xml changes")
		{
			@Override
			protected IStatus run(IProgressMonitor monitor)
			{
				try
				{
					List<String> changed = registry.changed(snapshot);
					if (!changed.isEmpty() && !display.isDisposed())
					{
						// 점검은 끝났지만 재파싱이 끝날 때까지는 다음 점검을 막아 같은 변경을 두 번 파싱하지 않는다.
						display.asyncExec(() -> {
							if (viewer.getControl().isDisposed())
								return;
							reparseKeepingExpansion(changed, () -> pomCheckRunning = false);
						});
						return Status.OK_STATUS;
					}
				}
				catch (RuntimeException e)
				{
					PluginLog.log(IStatus.WARNING, "Failed to check pom changes", e);
				}
				if (!display.isDisposed())
					display.asyncExec(() -> pomCheckRunning = false);
				return Status.OK_STATUS;
			}
		};
		job.setSystem(true);
		job.schedule();
	}

	/** 지정한 프로젝트들을 다시 파싱하고 트리를 갱신하되, 갱신 전에 펼쳐져 있던 노드는 다시 펼친다. */
	private void reparseKeepingExpansion(List<String> keys, Runnable done)
	{
		parseAsync(keys.stream().map(registry::fileOf).toList(), true, () -> {
			// 아직 화면의 노드는 옛 객체이므로 지금 펼쳐진 상태를 읽을 수 있다(반영 후 refresh 전). 파싱 중에 사용자가 펼친 것도 반영된다.
			Set<String> expanded = TreeExpansion.expandedPaths(viewer);
			boolean favoritesExpanded = viewer.getExpandedState(FavoriteNode.Folder.INSTANCE);
			viewer.getControl().setRedraw(false);
			try
			{
				viewer.refresh();
				setExpanded(TreeExpansion.find(registry.roots(), expanded), favoritesExpanded);
			}
			finally
			{
				viewer.getControl().setRedraw(true);
			}
			if (done != null)
				done.run();
		});
	}

	/** 노드에 표시할 마지막 빌드. 프로젝트 노드는 그 pom으로 실행한 빌드 중 대표 하나를 보여 준다. */
	private BuildStatus.Run buildOf(Object element)
	{
		if (element instanceof FavoriteNode f)
			return BuildStatus.of(f.entry());
		if (!(element instanceof MavenGoal g) || g.resolvePomFile() == null)
			return null;
		if (g.getType() == MavenGoal.Type.PROJECT)
			return BuildStatus.ofProject(PomRegistry.key(g.getPomFile()));
		return g.getGoal() == null ? null : BuildStatus.of(entry(g.resolvePomFile(), g));
	}

	/** 빌드 상태가 바뀌면 트리의 표시를 갱신한다. 빌드 스레드에서 불린다. */
	private void showBuildStatus()
	{
		Control control = viewer.getControl();
		if (control.isDisposed())
			return;
		control.getDisplay().asyncExec(() -> {
			if (!control.isDisposed())
				updateLabels(viewer, labels::textOf);
		});
	}

	/**
	 * 노드 구성은 그대로이고 표시만 바뀌었을 때, 이미 만들어진 항목 중 글자가 달라진 것만 갱신한다. 비용의 대부분은 SWT 항목의 글자를 다시 쓰는
	 * 일이라, 모든 항목을 갱신하면 {@code viewer.refresh()}보다 빠르지 않다.
	 *
	 * @param textOf 노드에 지금 표시해야 할 글자
	 */
	static void updateLabels(TreeViewer viewer, Function<Object, String> textOf)
	{
		Set<Object> changed = new HashSet<>();
		collectChanged(viewer.getTree().getItems(), textOf, changed);
		viewer.update(changed.toArray(), null);
	}

	private static void collectChanged(TreeItem[] items, Function<Object, String> textOf, Set<Object> changed)
	{
		for (TreeItem item : items)
		{
			// 한 번도 펼치지 않은 노드 아래에는 데이터가 없는 자리 표시용 항목만 있다.
			if (item.getData() == null)
				continue;
			if (!item.getText().equals(textOf.apply(item.getData())))
				changed.add(item.getData());
			collectChanged(item.getItems(), textOf, changed);
		}
	}

	/** 뷰가 닫힐 때 외부 선택 추적 리스너와 예약된 타이머 작업, 드롭 대상을 해제한다. */
	@Override
	public void dispose()
	{
		BuildStatus.removeListener(buildListener);
		getSite().getWorkbenchWindow().getSelectionService().removeSelectionListener(selectionTracker);
		if (dropTarget != null && !dropTarget.isDisposed())
			dropTarget.dispose();
		if (viewer != null && !viewer.getControl().isDisposed())
		{
			Display display = viewer.getControl().getDisplay();
			for (Runnable task : new Runnable[] {pomWatchTask, pendingFilter, pendingPrune})
			{
				if (task != null)
					display.timerExec(-1, task);
			}
		}
		registry.clear();
		super.dispose();
	}

	/** 입력이 잠시 멈출 때까지 기다렸다가 필터를 적용한다. 키를 누를 때마다 트리를 다시 그리지 않도록 한다. */
	private void scheduleFilter(Text filterBox)
	{
		Display display = filterBox.getDisplay();
		if (pendingFilter != null)
			display.timerExec(-1, pendingFilter);
		pendingFilter = () -> {
			pendingFilter = null;
			if (!filterBox.isDisposed())
				applyFilter(filterBox.getText());
		};
		display.timerExec(FILTER_DELAY_MS, pendingFilter);
	}

	/** 검색어를 갱신하고 트리를 다시 그린다. 필터 중에는 결과를 모두 펼치고, 해제하면 기본 펼침 깊이로 되돌린다. */
	private void applyFilter(String text)
	{
		String newText = text.trim().toLowerCase();
		if (newText.equals(filterText))
			return;
		filterText = newText;
		visibleNodes = null;
		// 갱신 도중 중간 상태가 그려지지 않게 해 refresh/expand 비용을 줄인다.
		viewer.getControl().setRedraw(false);
		try
		{
			viewer.refresh();
			if (filterText.isEmpty())
			{
				collapseToLevel2();
			}
			else if (visibleNodes().size() <= MAX_AUTO_EXPAND_NODES)
			{
				viewer.expandAll();
			}
			else
			{
				// 결과가 매우 많으면 전부 펼칠 때 SWT 항목을 수천 개 만들어 느려지므로 플러그인 단계까지만 펼친다.
				viewer.expandToLevel(PLUGIN_EXPAND_DEPTH);
			}
		}
		finally
		{
			viewer.getControl().setRedraw(true);
		}
	}

	/** 모든 노드를 접은 뒤 프로젝트와 2단계 노드까지만 다시 펼친다. 2단계 노드는 접힌 상태로 남지 않는다. */
	private void collapseToLevel2()
	{
		viewer.collapseAll();
		viewer.expandToLevel(TOP_LEVEL_EXPAND_DEPTH);
	}

	/** 즐겨찾기 항목의 표시 라벨이나 실행 문자열이 검색어를 포함하는지 본다. */
	private boolean matchesFilter(String entry)
	{
		return entryLabel(entry).toLowerCase().contains(filterText)
			|| GoalHistory.goalOf(entry).toLowerCase().contains(filterText);
	}

	/** 현재 검색어에 대해 보여줄 노드 집합을 반환한다. 필요할 때 한 번만 계산해 캐시한다. */
	private Set<MavenGoal> visibleNodes()
	{
		if (visibleNodes == null)
			visibleNodes = goalFilter.visibleNodes(registry.roots(), filterText);
		return visibleNodes;
	}

	/** Finder/Project Explorer 등에서 pom.xml 또는 프로젝트 폴더를 뷰로 끌어다 놓으면 자동 등록한다. */
	private void hookDragAndDrop()
	{
		dropTarget = PomDropSupport.install(viewer.getControl(), pomFile -> {
			addPom(pomFile);
			return true;
		}, registry::persist, msg -> PluginLog.log(IStatus.WARNING, msg, null));
	}

	/** 툴바를 구성한다. 각 버튼의 동작은 이 뷰의 메서드로 연결한다. */
	private void createActions()
	{
		ViewToolbar.build(getViewSite().getActionBars().getToolBarManager(), new ViewToolbar.Handler()
		{
			@Override
			public void run()
			{
				runSelectedGoal();
			}

			@Override
			public void update()
			{
				MavenProjectUpdater.updateSelected((IStructuredSelection) viewer.getSelection());
			}

			@Override
			public void add()
			{
				pomAdder().addViaDialog();
			}

			@Override
			public void addFromSelection()
			{
				pomAdder().addFromSelection();
			}

			@Override
			public void remove()
			{
				removeSelected();
			}

			@Override
			public void refresh()
			{
				refreshAll();
			}

			@Override
			public void expandAll()
			{
				// 자식이 있는 노드가 선택돼 있으면 그 하위만 펼치고, 아니면 트리 전체를 펼친다.
				Object selected = getSelectedContainer();
				if (selected != null)
					viewer.expandToLevel(selected, AbstractTreeViewer.ALL_LEVELS);
				else
					viewer.expandAll();
			}

			@Override
			public void collapseAll()
			{
				collapseToLevel2();
			}

			@Override
			public boolean useExternalMvn()
			{
				return useExternalMvn;
			}

			@Override
			public void setUseExternalMvn(boolean value)
			{
				useExternalMvn = value;
				ViewPreferences.setUseExternalMvn(value);
				if (value)
					MavenExecutor.prefetchLoginShellPath();
			}
		}, createFavoritesAction());
		Action effective = new Action(Messages.get("menu.effectivePom"), Action.AS_CHECK_BOX)
		{
			@Override
			public void run()
			{
				ViewPreferences.setEffectivePom(isChecked());
				refreshAll();
			}
		};
		effective.setChecked(ViewPreferences.effectivePom());
		// 커맨드로 넣어야 메뉴에 단축키가 함께 표시된다.
		getViewSite().getActionBars().getMenuManager().add(new CommandContributionItem(new CommandContributionItemParameter(
			getSite(), null, RUN_LAST_COMMAND, CommandContributionItem.STYLE_PUSH)));
		getViewSite().getActionBars().getMenuManager().add(new Separator());
		getViewSite().getActionBars().getMenuManager().add(effective);
		getViewSite().getActionBars().getMenuManager().add(new Separator());
		getViewSite().getActionBars().getMenuManager().add(
			action(Messages.get("favorites.export"), () -> chooseFavoritesFile(SWT.SAVE, this::exportFavorites)));
		getViewSite().getActionBars().getMenuManager().add(
			action(Messages.get("favorites.import"), () -> chooseFavoritesFile(SWT.OPEN, this::importFavorites)));
		getViewSite().getActionBars().getMenuManager().add(new Separator());
		// 뷰 메뉴(⋮)에서 설정 페이지를 바로 연다.
		getViewSite().getActionBars().getMenuManager().add(action(Messages.get("menu.preferences"), () ->
			PreferencesUtil.createPreferenceDialogOn(
				viewer.getControl().getShell(), MavenGoalsPreferencePage.ID, null, null).open()));
	}

	/**
	 * 더블클릭/Enter 공통 동작: 실행 가능한 노드(goal이 설정된 노드)는 실행하고,
	 * 폴더성 노드(프로젝트/Lifecycle/Plugins/플러그인)는 접기/펼치기를 토글한다.
	 */
	private void activateSelected()
	{
		if (isMultiSelection() && !selectedEntries().isEmpty())
		{
			runSelectedGoal();
		}
		else if (!selectedProfiles().isEmpty())
		{
			toggleProfiles(selectedProfiles());
		}
		else if (viewer.getSelection() instanceof IStructuredSelection ss
			&& (ss.getFirstElement() == FavoriteNode.Folder.INSTANCE || ss.getFirstElement() instanceof FavoriteNode.Group))
		{
			Object node = ss.getFirstElement();
			viewer.setExpandedState(node, !viewer.getExpandedState(node));
		}
		else if (viewer.getSelection() instanceof IStructuredSelection ss
			&& ss.getFirstElement() instanceof MavenGoal g
			&& g.getGoal() == null
			&& !MavenPomParser.children(g).isEmpty())
		{
			viewer.setExpandedState(g, !viewer.getExpandedState(g));
		}
		else
		{
			runSelectedGoal();
		}
	}

	/** 선택된 노드들 중 실행 가능한 것(goal, 즐겨찾기 항목)의 실행 항목을 pom별로 하나씩 묶어 반환한다. 폴더성 노드는 무시한다. */
	private List<String> selectedEntries()
	{
		List<String> entries = new ArrayList<>();
		if (viewer.getSelection() instanceof IStructuredSelection ss)
		{
			for (Object o : ss.toArray())
			{
				if (o instanceof FavoriteNode f)
					entries.add(f.entry());
				else if (o instanceof MavenGoal g && g.getGoal() != null && g.resolvePomFile() != null)
					entries.add(entry(g.resolvePomFile(), g));
			}
		}
		return GoalBatch.combine(entries);
	}

	/** 선택된 프로파일 노드들. */
	private List<MavenGoal> selectedProfiles()
	{
		List<MavenGoal> result = new ArrayList<>();
		if (viewer.getSelection() instanceof IStructuredSelection ss)
		{
			for (Object o : ss.toArray())
			{
				if (o instanceof MavenGoal g && g.getType() == MavenGoal.Type.PROFILE)
					result.add(g);
			}
		}
		return result;
	}

	/** 프로파일들의 체크를 바꾸고 저장한다. 여럿이면 하나라도 꺼져 있을 때 모두 켜고, 모두 켜져 있으면 모두 끈다. */
	private void toggleProfiles(List<MavenGoal> nodes)
	{
		if (nodes.isEmpty())
			return;
		boolean on = !nodes.stream().allMatch(profiles::isChecked);
		nodes.forEach(p -> profiles.setChecked(p, on));
		ViewPreferences.saveProfiles(profiles);
		updateLabels(viewer, labels::textOf);
	}

	/** x가 프로파일 라벨 맨 앞의 체크박스 글자(☐) 위인지 여부. */
	private static boolean isOnCheckBox(TreeItem item, int x)
	{
		Rectangle text = item.getTextBounds(0);
		return x >= text.x && x < text.x + text.height;
	}

	/** 트리에서 노드를 둘 이상 선택했는지 여부. */
	private boolean isMultiSelection()
	{
		return viewer.getSelection() instanceof IStructuredSelection ss && ss.size() > 1;
	}

	/**
	 * 선택된 goal을 실행한다. 더블클릭과 Run 툴바 버튼이 공유하는 로직. 같은 프로젝트의 goal을 여러 개 선택했으면 트리 순서대로 이어 붙여 한 번에
	 * 실행하고(예: mvn clean package), 여러 프로젝트에 걸쳐 있으면 차례로 실행할지 동시에 실행할지 물어본다.
	 */
	private void runSelectedGoal()
	{
		launchSelected(false);
	}

	/** 선택된 goal을 실행하거나(debug=false) 디버거를 붙여 실행한다. */
	private void launchSelected(boolean debug)
	{
		List<String> entries = selectedEntries();
		if (entries.size() < 2)
		{
			entries.forEach(e -> runEntry(e, debug));
			return;
		}
		if (sortingEntries)
			return;
		sortingEntries = true;
		Display display = viewer.getControl().getDisplay();
		// 순서를 정하려면 하위 모듈까지 pom을 모두 읽어야 하므로 UI 스레드 밖에서 한다.
		AtomicReference<List<String>> ordered = new AtomicReference<>();
		Job job = new Job(Messages.get("job.buildOrder"))
		{
			@Override
			protected IStatus run(IProgressMonitor monitor)
			{
				ordered.set(BuildOrder.sort(entries));
				return monitor.isCanceled() ? Status.CANCEL_STATUS : Status.OK_STATUS;
			}
		};
		// 시작하기 전에 취소되면 run()이 불리지 않으므로, 끝난 뒤의 처리는 리스너에서 한다.
		job.addJobChangeListener(new JobChangeAdapter()
		{
			@Override
			public void done(IJobChangeEvent event)
			{
				if (display.isDisposed())
					return;
				display.asyncExec(() -> {
					sortingEntries = false;
					if (event.getResult().isOK() && !viewer.getControl().isDisposed())
						confirmAndRun(entries, ordered.get(), debug);
				});
			}
		});
		job.setPriority(Job.SHORT);
		job.schedule();
	}

	/**
	 * 여러 프로젝트를 차례로 실행할지 동시에 실행할지 물어보고 실행한다.
	 *
	 * @param entries 선택한 순서
	 * @param ordered 의존 순서
	 */
	private void confirmAndRun(List<String> entries, List<String> ordered, boolean debug)
	{
		StringBuilder message = new StringBuilder(Messages.get("run.confirm.message", entries.size())).append("\n");
		for (int i = 0; i < Math.min(ordered.size(), MAX_CONFIRM_LINES); i++)
			message.append('\n').append(i + 1).append(". ").append(entryLabel(ordered.get(i)));
		if (ordered.size() > MAX_CONFIRM_LINES)
			message.append("\n...");
		int choice = MessageDialog.open(
			MessageDialog.QUESTION,
			viewer.getControl().getShell(),
			Messages.get("run.confirm.title"),
			message.toString(),
			SWT.NONE,
			Messages.get("run.confirm.inOrder"),
			Messages.get("run.confirm.atOnce"),
			Messages.get("run.confirm.cancel"));
		if (choice == 0)
			runInOrder(ordered, debug);
		else if (choice == 1)
			entries.forEach(e -> runEntry(e, debug));
	}

	/** 항목들을 하나씩 차례로 실행한다. 하나가 실패하면 나머지는 실행하지 않는다. */
	private void runInOrder(List<String> entries, boolean debug)
	{
		// 뷰를 닫아도 나머지가 이어지도록, 필요한 것을 지금 모두 정해 둔다.
		List<BuildQueue.Item> items = new ArrayList<>();
		for (String entry : entries)
		{
			items.add(new BuildQueue.Item(
				registry.fileOf(GoalHistory.pomOf(entry)), GoalHistory.goalOf(entry), commandOf(entry)));
			addRecent(entry);
		}
		BuildQueue.run(items, useExternalMvn, debug);
	}

	/** 항목을 실행할 실제 명령. 트리에서 체크한 프로파일을 붙인다. */
	private String commandOf(String entry)
	{
		return ProfileSelection.withProfiles(
			GoalHistory.goalOf(entry), profiles.activeFor(registry.roots(), GoalHistory.pomOf(entry)));
	}

	/** 트리에서 선택된 즐겨찾기 항목. 선택이 즐겨찾기 항목이 아니면 null. */
	private FavoriteNode selectedFavorite()
	{
		return viewer.getSelection() instanceof IStructuredSelection ss && ss.getFirstElement() instanceof FavoriteNode f
			? f : null;
	}

	/** 즐겨찾기/최근 실행 항목 문자열("pom경로\tgoal")을 만든다. */
	private static String entry(File pom, MavenGoal g)
	{
		return GoalHistory.entry(PomRegistry.key(pom), MavenExecutor.goalString(g));
	}

	/** pom 경로의 프로젝트 이름. 즐겨찾기 그룹 이름으로 pom의 artifactId를 쓴다. */
	private String projectLabel(String pomPath)
	{
		return MavenPomParser.artifactIdOf(new File(pomPath));
	}

	/** 메뉴에 표시할 라벨("프로젝트 : goal")을 만든다. */
	private String entryLabel(String entry)
	{
		String name = history.nameOf(entry);
		return projectLabel(GoalHistory.pomOf(entry)) + " : "
			+ (name != null ? name : GoalLabels.shorten(GoalHistory.goalOf(entry)));
	}

	/**
	 * 라벨을 메뉴 Action 텍스트로 쓸 수 있게 만든다. JFace는 텍스트의 마지막 '@'(탭이 없을 때) 뒤를 단축키 표기로 해석해 떼어내므로 "antrun:run@js"가
	 * "antrun:run"으로 잘린다. 끝에 탭을 붙이면 '@'가 그대로 보인다. '&'는 니모닉이므로 '&&'로 이스케이프한다.
	 */
	private static String menuText(String label)
	{
		return label.replace("&", "&&") + "\t";
	}

	/** 노드가 즐겨찾기에 등록돼 있는지 확인한다. */
	private boolean isFavorite(MavenGoal g)
	{
		File pom = g.resolvePomFile();
		return g.getGoal() != null && pom != null && history.isFavorite(entry(pom, g));
	}

	/** 즐겨찾기 등록/해제를 토글하고 저장한다. */
	private void toggleFavorite(MavenGoal g)
	{
		File pom = g.resolvePomFile();
		if (pom == null || g.getGoal() == null)
			return;
		toggleFavorite(entry(pom, g));
	}

	/** 항목의 즐겨찾기를 토글하고 저장한 뒤 트리를 갱신한다. */
	private void toggleFavorite(String entry)
	{
		boolean first = history.favorites().isEmpty();
		history.toggleFavorite(entry);
		saveGoalLists();
		viewer.refresh();
		// 첫 즐겨찾기를 추가해 폴더가 새로 생겼으면 펼쳐서 바로 보이게 한다.
		if (first)
			viewer.setExpandedState(FavoriteNode.Folder.INSTANCE, true);
		// 새로 생긴 프로젝트 그룹은 바로 보이게 펼친다.
		if (history.isFavorite(entry))
			viewer.setExpandedState(new FavoriteNode.Group(GoalHistory.pomOf(entry)), true);
		updateFavoritesIcon();
	}

	/**
	 * 이름과 명령을 물어 즐겨찾기로 저장한다.
	 *
	 * @param old 고칠 즐겨찾기. 새로 추가하는 것이면 null
	 * @param initial 대화상자에 처음 채워 둘 항목
	 */
	private void editFavorite(String old, String initial)
	{
		String name = history.nameOf(initial);
		FavoriteDialog dialog = new FavoriteDialog(
			viewer.getControl().getShell(),
			name == null ? "" : name,
			GoalHistory.goalOf(initial));
		if (dialog.open() != Window.OK)
			return;
		String pom = GoalHistory.pomOf(initial);
		String entry = GoalHistory.entry(pom, dialog.command().trim().replaceAll("[\\t\\r\\n]+", " "));
		history.putFavorite(old, entry, dialog.name());
		saveGoalLists();
		viewer.refresh();
		viewer.setExpandedState(FavoriteNode.Folder.INSTANCE, true);
		viewer.setExpandedState(new FavoriteNode.Group(pom), true);
		viewer.setSelection(new StructuredSelection(new FavoriteNode(entry)), true);
	}

	/** 선택한 즐겨찾기 항목을 즐겨찾기에서 빼는 메뉴 Action을 만든다. */
	private Action removeFavoriteAction(FavoriteNode favorite)
	{
		return new Action(Messages.get("favorites.remove"))
		{
			@Override
			public void run()
			{
				toggleFavorite(favorite.entry());
			}
		};
	}

	/** 최근 실행 목록 맨 앞에 추가하고(중복 제거, 최대 10개 유지) 저장한다. */
	private void addRecent(String entry)
	{
		history.addRecent(entry);
		saveGoalLists();
	}

	/** 즐겨찾기/최근 실행 목록을 preference에서 읽는다(최근 실행은 최대 개수까지만). */
	private void loadGoalLists()
	{
		ViewPreferences.loadHistory(history);
		// 이전 버전은 절대 경로를 키로 저장했다. 지금의 정규 경로 키로 맞춰서(중복은 합침) 즐겨찾기 별표와 실행 항목이 계속 일치하게 한다.
		if (history.rekey(path -> PomRegistry.key(new File(path))))
			saveGoalLists();
	}

	/** 즐겨찾기/최근 실행 목록을 preference에 저장한다. */
	private void saveGoalLists()
	{
		ViewPreferences.saveHistory(history);
	}

	/**
	 * 삭제된 pom.xml을 정리한다. 파일이 없어진 등록 프로젝트는 트리와 등록 목록에서 빼고, 그 pom의 즐겨찾기와 최근 실행 항목도 함께 지운다.
	 * 뷰가 활성화될 때, 새로고침할 때, 실행 목록을 열 때 호출한다.
	 */
	private void pruneMissingPoms()
	{
		boolean projectsChanged = registry.pruneMissing();
		boolean historyChanged = history.prune(path -> new File(path).isFile());
		if (projectsChanged)
		{
			visibleNodes = null;
			registry.persist();
		}
		if (historyChanged)
			saveGoalLists();
		if (projectsChanged || historyChanged)
		{
			viewer.refresh();
			updateFavoritesIcon();
		}
	}

	/** 항목을 현재 실행 방식(외부 mvn/내장)으로 실행하고 최근 목록에 올린다. */
	private void runEntry(String entry)
	{
		runEntry(entry, false);
	}

	private void runEntry(String entry, boolean debug)
	{
		File pom = registry.fileOf(GoalHistory.pomOf(entry));
		if (!pom.isFile())
		{
			pruneMissingPoms();
			return;
		}
		addRecent(entry);
		MavenExecutor.run(pom, GoalHistory.goalOf(entry), commandOf(entry), useExternalMvn, debug);
	}

	/** 마지막 빌드가 멀티 모듈 빌드 중간에 실패했으면, 실패한 모듈부터 이어서 실행하는 메뉴를 추가한다. */
	private void addResumeAction(IMenuManager m, BuildStatus.Run run)
	{
		if (run != null && run.resumeFrom() != null)
			m.add(action(menuText(Messages.get("menu.resume", run.resumeFrom())), () -> resume(run)));
	}

	private void chooseFavoritesFile(int style, Consumer<Path> action)
	{
		FileDialog dialog = new FileDialog(viewer.getControl().getShell(), style);
		dialog.setText(Messages.get(style == SWT.SAVE ? "favorites.export" : "favorites.import"));
		dialog.setFilterExtensions(new String[] { "*.txt", "*.*" });
		if (style == SWT.SAVE)
		{
			dialog.setFileName("maven-goals-favorites.txt");
			dialog.setOverwrite(true);
		}
		String path = dialog.open();
		if (path != null)
			action.accept(Path.of(path));
	}

	private void exportFavorites(Path file)
	{
		try
		{
			Files.writeString(file, FavoritesFile.write(history));
		}
		catch (IOException e)
		{
			PluginLog.log(IStatus.WARNING, "Cannot export the favorites to " + file, e);
			MessageDialog.openError(
				viewer.getControl().getShell(),
				Messages.get("favorites.export"),
				Messages.get("favorites.export.failed", file, String.valueOf(e.getMessage())));
		}
	}

	/** 파일의 즐겨찾기를 더하고 결과를 알린다. 프로젝트는 경로로 찾고, 없으면 등록된 프로젝트 중에서 좌표로 찾는다. */
	private void importFavorites(Path file)
	{
		if (!stateRestored)
		{
			whenLoaded.add(() -> importFavorites(file));
			return;
		}
		String title = Messages.get("favorites.import");
		try
		{
			FavoritesFile.Result result = FavoritesFile.merge(Files.readString(file), history, registry.projectKeys());
			saveGoalLists();
			viewer.refresh();
			updateFavoritesIcon();
			StringBuilder message = new StringBuilder(
				Messages.get("favorites.import.done", result.added(), result.existing()));
			if (!result.unmatched().isEmpty())
			{
				message.append("\n\n").append(Messages.get("favorites.import.unmatched", result.unmatched().size()));
				result.unmatched().stream().limit(MAX_CONFIRM_LINES).forEach(u -> message.append("\n- ").append(u));
				if (result.unmatched().size() > MAX_CONFIRM_LINES)
					message.append("\n...");
			}
			MessageDialog.openInformation(viewer.getControl().getShell(), title, message.toString());
		}
		catch (IOException e)
		{
			PluginLog.log(IStatus.WARNING, "Cannot import the favorites from " + file, e);
			MessageDialog.openError(
				viewer.getControl().getShell(), title, Messages.get("favorites.import.failed", file));
		}
	}

	/** 항목들을 실행하는 터미널 명령을 한 줄에 하나씩 클립보드에 복사하는 메뉴. */
	private Action copyCommandAction(List<String> entries)
	{
		return action(Messages.get("menu.copyCommand"), () -> {
			String text = entries.stream()
				.map(e -> ShellCommand.of(registry.fileOf(GoalHistory.pomOf(e)), commandOf(e)))
				.collect(Collectors.joining(System.lineSeparator()));
			Clipboard clipboard = new Clipboard(viewer.getControl().getDisplay());
			try
			{
				clipboard.setContents(new Object[] { text }, new Transfer[] { TextTransfer.getInstance() });
			}
			finally
			{
				clipboard.dispose();
			}
		});
	}

	/** 테스트 결과를 JUnit 뷰로 여는 메뉴를 추가한다. 프로젝트 노드에는 항상, goal과 즐겨찾기에는 이번 세션에 실행한 적이 있을 때만 보인다. */
	private void addTestResultsAction(IMenuManager m, File pom, BuildStatus.Run run, boolean project)
	{
		boolean finished = run != null && run.state() != BuildStatus.State.RUNNING;
		if (pom == null || !project && !finished)
			return;
		m.add(action(Messages.get("menu.testResults"), () -> TestResults.open(
			pom,
			finished ? run.startedAt() : 0,
			project,
			() -> MessageDialog.openInformation(
				viewer.getControl().getShell(),
				Messages.get("menu.testResults"),
				Messages.get("testResults.none")))));
	}

	/** 실패한 빌드를 같은 명령(프로파일 포함)으로 이어서 실행한다. 결과는 원래 항목에 표시하고, 최근 실행 목록에는 따로 넣지 않는다. */
	private void resume(BuildStatus.Run run)
	{
		File pom = registry.fileOf(GoalHistory.pomOf(run.entry()));
		if (!pom.isFile())
		{
			pruneMissingPoms();
			return;
		}
		MavenExecutor.run(
			pom,
			GoalHistory.goalOf(run.entry()),
			ResumeHint.resumeCommand(run.command(), run.resumeFrom()),
			useExternalMvn,
			false);
	}

	/** 마지막으로 실행한 항목을 다시 실행한다(단축키/뷰 메뉴용). pom이 사라진 항목은 건너뛰고, 실행한 적이 없으면 안내한다. */
	public void runLast()
	{
		pruneMissingPoms();
		if (history.recents().isEmpty())
		{
			MessageDialog.openInformation(
				viewer.getControl().getShell(),
				Messages.get("runLast.none.title"),
				Messages.get("runLast.none.message"));
			return;
		}
		runEntry(history.recents().get(0));
	}

	/** number번(1부터) 즐겨찾기를 실행한다(단축키용). 그 번호의 즐겨찾기가 없으면 안내한다. */
	public void runFavorite(int number)
	{
		if (!stateRestored)
		{
			whenLoaded.add(() -> runFavorite(number));
			return;
		}
		pruneMissingPoms();
		String entry = history.favorite(number);
		if (entry != null)
			runEntry(entry);
		else
			MessageDialog.openInformation(
				viewer.getControl().getShell(),
				Messages.get("runFavorite.none.title"),
				Messages.get("runFavorite.none.message", number));
	}

	/** 즐겨찾기의 단축키 번호(1~9)를 바꾸는 하위 메뉴. 고른 자리로 옮기고 나머지는 밀린다. */
	private IMenuManager shortcutMenu(String entry)
	{
		MenuManager menu = new MenuManager(Messages.get("favorites.shortcut"));
		for (int i = 1; i <= Math.min(FavoriteNumbers.MAX, history.favorites().size()); i++)
		{
			int number = i;
			Action item = new Action(String.valueOf(number), Action.AS_RADIO_BUTTON)
			{
				@Override
				public void run()
				{
					if (!isChecked())
						return;
					history.moveFavorite(entry, number);
					saveGoalLists();
					viewer.refresh();
				}
			};
			item.setChecked(history.numberOf(entry) == number);
			menu.add(item);
		}
		return menu;
	}

	/**
	 * 편집기의 커서 위치에 있는 테스트를 실행한다. 등록된 멀티 모듈 프로젝트의 모듈이면, 형제 모듈을 install 해 두지 않아도 되도록 루트에서 의존 모듈과 함께
	 * 실행한다.
	 */
	public void runTest(IEditorPart editor)
	{
		if (!stateRestored)
		{
			whenLoaded.add(() -> runTest(editor));
			return;
		}
		EditorTest test = null;
		File pom = null;
		try
		{
			test = EditorTest.at(editor);
			pom = test == null ? null : TestSelector.nearestPom(test.file());
		}
		catch (JavaModelException e)
		{
			PluginLog.log(IStatus.WARNING, "Cannot find the test in the editor", e);
		}
		if (pom == null)
		{
			MessageDialog.openInformation(
				viewer.getControl().getShell(),
				Messages.get("runTest.none.title"),
				Messages.get("runTest.none.message"));
			return;
		}
		// Maven은 디스크의 파일을 컴파일하므로 먼저 저장한다. 저장을 취소하면 실행하지 않는다.
		if (!editor.getSite().getPage().saveEditor(editor, true))
			return;
		MavenGoal module = registry.projectOf(PomRegistry.key(pom));
		String fromRoot = module == null
			? null : ModuleRun.entryFor(module, TestSelector.rootCommand(test.className(), test.method()));
		runEntry(fromRoot != null
			? fromRoot
			: GoalHistory.entry(PomRegistry.key(pom), TestSelector.command(test.className(), test.method())));
	}

	/** 대화상자로 goal과 옵션을 정해 실행한다. PROJECT 노드는 기본 goal로 "clean install"을 제안한다. 사용한 옵션은 다음 실행을 위해 저장한다. */
	private void runWithOptions(MavenGoal g)
	{
		File pom = g.resolvePomFile();
		if (pom != null)
			runWithOptions(pom, g.getName(), g.getType() == MavenGoal.Type.PROJECT ? "clean install" : MavenExecutor.goalString(g));
	}

	/** 대화상자를 title과 initialGoals로 열고, 확인하면 pom에 대해 실행한다. */
	private void runWithOptions(File pom, String title, String initialGoals)
	{
		RunOptions last = ViewPreferences.loadRunOptions();
		// 트리에서 체크한 프로파일이 있으면 지난번 값 대신 그것을 채워 둔다.
		List<String> active = profiles.activeFor(registry.roots(), PomRegistry.key(pom));
		if (!active.isEmpty())
			last = last.withProfiles(ProfileSelection.hasProfiles(initialGoals) ? List.of() : active);
		RunOptionsDialog dialog = new RunOptionsDialog(
			viewer.getControl().getShell(),
			title,
			initialGoals,
			last,
			MavenPomParser.profileIds(pom),
			commandLine -> editFavorite(null, GoalHistory.entry(PomRegistry.key(pom), commandLine)));
		if (dialog.open() != Window.OK)
			return;
		RunOptions chosen = dialog.getOptions();
		ViewPreferences.saveRunOptions(chosen);
		String commandLine = dialog.getCommandLine();
		if (commandLine.isEmpty())
			return;
		addRecent(GoalHistory.entry(PomRegistry.key(pom), commandLine));
		// 대화상자에서 프로파일을 직접 정했으므로 트리에서 체크한 것을 다시 붙이지 않는다.
		MavenExecutor.run(pom, commandLine, commandLine, useExternalMvn, dialog.isDebug());
	}

	/** 트리 우클릭 메뉴: 실행 가능한 노드에 대해 Run과 즐겨찾기 추가/해제를 제공한다. */
	private void hookContextMenu()
	{
		MenuManager manager = new MenuManager();
		manager.setRemoveAllWhenShown(true);
		manager.addMenuListener(m -> {
			if (isMultiSelection())
			{
				fillMultiSelectionMenu(m);
				return;
			}
			FavoriteNode favorite = selectedFavorite();
			if (favorite != null)
			{
				m.add(new Action(Messages.get("menu.run"))
				{
					@Override
					public void run()
					{
						runEntry(favorite.entry());
					}
				});
				m.add(action(Messages.get("menu.debug"), () -> runEntry(favorite.entry(), true)));
				addResumeAction(m, buildOf(favorite));
				addTestResultsAction(m, registry.fileOf(GoalHistory.pomOf(favorite.entry())), buildOf(favorite), false);
				m.add(copyCommandAction(List.of(favorite.entry())));
				m.add(new Separator());
				m.add(action(Messages.get("favorites.edit"), () -> editFavorite(favorite.entry(), favorite.entry())));
				m.add(shortcutMenu(favorite.entry()));
				m.add(removeFavoriteAction(favorite));
				return;
			}
			if (!(viewer.getSelection() instanceof IStructuredSelection ss) || !(ss.getFirstElement() instanceof MavenGoal g))
				return;
			if (g.getType() == MavenGoal.Type.PROFILE)
			{
				m.add(action(
					Messages.get(profiles.isChecked(g) ? "menu.profile.off" : "menu.profile.on"),
					() -> toggleProfiles(List.of(g))));
			}
			if (g.getGoal() != null)
			{
				m.add(new Action(Messages.get("menu.run"))
				{
					@Override
					public void run()
					{
						runSelectedGoal();
					}
				});
				m.add(action(Messages.get("menu.debug"), () -> launchSelected(true)));
			}
			if (g.getGoal() != null || g.getType() == MavenGoal.Type.PROJECT)
			{
				m.add(new Action(Messages.get("menu.runWithOptions"))
				{
					@Override
					public void run()
					{
						runWithOptions(g);
					}
				});
			}
			addResumeAction(m, buildOf(g));
			if (g.getGoal() != null || g.getType() == MavenGoal.Type.PROJECT)
				addTestResultsAction(m, g.resolvePomFile(), buildOf(g), g.getType() == MavenGoal.Type.PROJECT);
			if (g.getGoal() != null)
				m.add(copyCommandAction(selectedEntries()));
			addRootRunActions(m, List.of(g));
			if (g.getType() == MavenGoal.Type.PROJECT)
			{
				m.add(new Action(Messages.get("menu.remove"))
				{
					@Override
					public void run()
					{
						removeSelected();
					}
				});
			}
			if (g.getGoal() != null)
			{
				m.add(new Action(isFavorite(g) ? Messages.get("favorites.remove") : Messages.get("favorites.add"))
				{
					@Override
					public void run()
					{
						toggleFavorite(g);
					}
				});
			}
			addOpenActions(m, g);
		});
		viewer.getControl().setMenu(manager.createContextMenu(viewer.getControl()));
	}

	/** 여러 노드를 선택했을 때의 우클릭 메뉴. 한 프로젝트의 goal들이면 합쳐진 명령을 그대로 보여 주고 옵션 실행/즐겨찾기도 제공한다. */
	private void fillMultiSelectionMenu(IMenuManager m)
	{
		List<String> entries = selectedEntries();
		if (!entries.isEmpty())
		{
			String label = entries.size() == 1
				? Messages.get("menu.runCombined", GoalLabels.shorten(GoalHistory.goalOf(entries.get(0))))
				: Messages.get("menu.runProjects", entries.size());
			m.add(action(menuText(label), this::runSelectedGoal));
			m.add(copyCommandAction(entries));
		}
		if (viewer.getSelection() instanceof IStructuredSelection ss)
			addRootRunActions(m, ss.toList());
		if (entries.size() == 1)
		{
			String entry = entries.get(0);
			String goals = GoalHistory.goalOf(entry);
			m.add(action(Messages.get("menu.debug"), () -> launchSelected(true)));
			addResumeAction(m, BuildStatus.of(entry));
			m.add(action(Messages.get("menu.runWithOptions"), () -> runWithOptions(
				registry.fileOf(GoalHistory.pomOf(entry)), projectLabel(GoalHistory.pomOf(entry)), goals)));
			m.add(action(
				Messages.get(history.isFavorite(entry) ? "favorites.remove" : "favorites.add"),
				() -> toggleFavorite(entry)));
		}
		if (viewer.getSelection() instanceof IStructuredSelection ss
			&& Arrays.stream(ss.toArray()).allMatch(o -> o instanceof MavenGoal g && g.getType() == MavenGoal.Type.PROJECT))
		{
			m.add(action(Messages.get("menu.remove"), this::removeSelected));
		}
	}

	/** 하위 모듈의 phase나 모듈 자체를 선택했으면 루트에서 의존 모듈과 함께(-pl ... -am) 실행하는 메뉴를 추가한다. */
	private void addRootRunActions(IMenuManager m, List<?> selection)
	{
		String entry = ModuleRun.entryFor(selection);
		if (entry != null)
		{
			m.add(action(menuText(Messages.get("menu.runFromRoot", ModuleRun.selector(entry))), () -> runEntry(entry)));
		}
		else if (selection.size() == 1 && selection.get(0) instanceof MavenGoal g && g.getType() == MavenGoal.Type.PROJECT)
		{
			String forModule = ModuleRun.entryFor(g, "clean install");
			if (forModule != null)
				m.add(action(Messages.get("menu.runFromRootWithOptions"), () -> runWithOptions(
					registry.fileOf(GoalHistory.pomOf(forModule)), g.getName(), GoalHistory.goalOf(forModule))));
		}
	}

	/** 노드가 속한 pom.xml과 그 폴더를 여는 메뉴를 추가한다. */
	private void addOpenActions(IMenuManager m, MavenGoal g)
	{
		if (g.resolvePomFile() == null)
			return;
		m.add(new Separator());
		m.add(action(Messages.get("menu.openPom"), () -> PomOpener.openPom(getSite().getPage(), g)));
		m.add(action(Messages.get("menu.openFolder"), () -> PomOpener.openFolder(getSite().getPage(), g)));
		m.add(action(Messages.get("menu.openTerminal"), () -> PomOpener.openTerminal(getSite().getPage(), g)));
	}

	/** 누르면 body를 실행하는 메뉴 Action을 만든다. */
	private static Action action(String text, Runnable body)
	{
		return new Action(text)
		{
			@Override
			public void run()
			{
				body.run();
			}
		};
	}

	/** 선택한 goal이 즐겨찾기면 채워진 별, 아니면 빈 별 아이콘을 툴바 버튼에 표시한다. */
	private void updateFavoritesIcon()
	{
		if (favoritesAction == null)
			return;
		boolean on = selectedFavorite() != null
			|| viewer.getSelection() instanceof IStructuredSelection ss
				&& ss.getFirstElement() instanceof MavenGoal g
				&& isFavorite(g);
		favoritesAction.setImageDescriptor(
			AbstractUIPlugin.imageDescriptorFromPlugin(
				"com.kcube.mavenview",
				on ? "icons/favorite_on.png" : "icons/favorite.png"));
	}

	/** 툴바의 즐겨찾기/최근 실행 버튼을 만든다. 별을 누르면 목록 메뉴가 바로 열리고, 항목을 고르면 실행한다. */
	private Action createFavoritesAction()
	{
		Action action = new Action(Messages.get("favorites.action"))
		{
			@Override
			public void run()
			{
				showGoalMenu();
			}
		};
		favoritesAction = action;
		action.setToolTipText(Messages.get("favorites.tooltip"));
		updateFavoritesIcon();
		return action;
	}

	/** 마우스 위치(눌린 별 버튼 근처)에 즐겨찾기/최근 실행 메뉴를 띄운다. */
	private void showGoalMenu()
	{
		Control control = viewer.getControl();
		MenuManager manager = new MenuManager();
		fillGoalMenu(manager);
		Menu menu = manager.createContextMenu(control);
		// 메뉴가 닫히면 정리한다(선택한 항목의 run()이 먼저 실행된 뒤에 해제되도록 비동기로).
		menu.addListener(SWT.Hide, e -> control.getDisplay().asyncExec(() -> {
			if (!menu.isDisposed())
				menu.dispose();
			manager.dispose();
		}));
		Point p = control.getDisplay().getCursorLocation();
		menu.setLocation(p.x, p.y);
		menu.setVisible(true);
	}

	/** 드롭다운 메뉴 내용을 채운다: 즐겨찾기, 구분선, 최근 실행, 최근 목록 지우기. */
	private void fillGoalMenu(MenuManager manager)
	{
		pruneMissingPoms();
		// 선택한 goal이 있으면 메뉴 맨 위에서 즐겨찾기에 추가/해제할 수 있다.
		if (viewer.getSelection() instanceof IStructuredSelection ss
			&& ss.getFirstElement() instanceof MavenGoal g
			&& g.getGoal() != null)
		{
			manager.add(new Action(Messages.get(isFavorite(g) ? "favorites.remove" : "favorites.add"))
			{
				@Override
				public void run()
				{
					toggleFavorite(g);
				}
			});
			manager.add(new Separator());
		}
		FavoriteNode selected = selectedFavorite();
		if (selected != null)
		{
			manager.add(removeFavoriteAction(selected));
			manager.add(new Separator());
		}
		if (history.favorites().isEmpty() && history.recents().isEmpty())
		{
			Action empty = new Action(Messages.get("favorites.empty"))
			{
			};
			empty.setEnabled(false);
			manager.add(empty);
			return;
		}
		for (String e : history.favorites())
		{
			int number = history.numberOf(e);
			manager.add(new Action(menuText("\u2605 " + (number <= FavoriteNumbers.MAX ? number + "  " : "") + entryLabel(e)))
			{
				@Override
				public void run()
				{
					runEntry(e);
				}
			});
		}
		if (!history.favorites().isEmpty() && !history.recents().isEmpty())
			manager.add(new Separator());
		for (String e : history.recents())
		{
			manager.add(new Action(menuText(entryLabel(e)))
			{
				@Override
				public void run()
				{
					runEntry(e);
				}
			});
		}
		if (!history.recents().isEmpty())
		{
			manager.add(new Separator());
			manager.add(new Action(Messages.get("favorites.clearRecent"))
			{
				@Override
				public void run()
				{
					history.clearRecents();
					saveGoalLists();
				}
			});
		}
	}

	/** Expand All 범위를 선택 노드 하위로 한정하기 위해, 자식이 있는 노드가 선택돼 있으면 그 노드를 반환한다. */
	private Object getSelectedContainer()
	{
		if (viewer.getSelection() instanceof IStructuredSelection ss
			&& !ss.isEmpty()
			&& ss.getFirstElement() instanceof MavenGoal g
			&& !MavenPomParser.children(g).isEmpty())
		{
			return g;
		}
		return null;
	}

	/** pom.xml 추가 대화상자 흐름(파일 선택, 선택한 프로젝트에서 자동 탐색)을 담당하는 도우미. */
	private PomAdder pomAdder()
	{
		return new PomAdder(
			viewer.getControl().getShell(),
			selectionTracker,
			registry::contains,
			this::addPom,
			registry::persist);
	}

	/**
	 * 선택된 PROJECT 노드들을 등록 목록과 트리에서 제거한다.
	 */
	private void removeSelected()
	{
		if (viewer.getSelection() instanceof IStructuredSelection ss)
		{
			// 즐겨찾기 항목이 선택돼 있으면 DEL 은 즐겨찾기 해제로 동작한다.
			// 프로젝트 그룹이나 폴더를 선택했으면 그 안의 항목 전체가 대상이다.
			List<String> favs = Arrays.stream(ss.toArray()).flatMap(o -> {
				if (o instanceof FavoriteNode f)
					return java.util.stream.Stream.of(f.entry());
				if (o instanceof FavoriteNode.Group g)
					return history.favorites().stream().filter(e -> GoalHistory.pomOf(e).equals(g.pom()));
				if (o == FavoriteNode.Folder.INSTANCE)
					return history.favorites().stream();
				return java.util.stream.Stream.<String>empty();
			}).distinct().toList();
			if (!favs.isEmpty())
			{
				favs.forEach(history::toggleFavorite);
				saveGoalLists();
				viewer.refresh();
				updateFavoritesIcon();
				return;
			}
			long count = Arrays.stream(ss.toArray())
				.filter(o -> o instanceof MavenGoal g && g.getType() == MavenGoal.Type.PROJECT).count();
			if (count >= 2 && !MessageDialog.openConfirm(viewer.getControl().getShell(),
				Messages.get("remove.confirm.title"), Messages.get("remove.confirm.message", count)))
			{
				return;
			}
			visibleNodes = null;
			boolean changed = false;
			for (Object o : ss.toArray())
			{
				if (o instanceof MavenGoal g && g.getType() == MavenGoal.Type.PROJECT)
				{
					changed |= registry.remove(PomRegistry.key(g.resolvePomFile()));
				}
			}
			if (changed)
			{
				registry.persist();
				viewer.refresh();
			}
		}
	}

	/**
	 * 등록된 모든 pom.xml을 다시 파싱해 트리를 최신 상태로 갱신한다(단축키/새로고침 버튼용).
	 */
	public void refreshAll()
	{
		PomRegistry.clearKeyCache();
		PomRegistry.clearEffectivePomCache();
		pruneMissingPoms();
		reparseKeepingExpansion(registry.keys(), null);
	}

	/** 새 pom.xml 하나를 파싱해 등록하고, 트리를 갱신한 뒤 Lifecycle/Plugins까지 펼쳐 보여준다. */
	private void addPom(File pomFile)
	{
		parseAsync(List.of(pomFile), false, () -> {
			viewer.refresh();
			viewer.expandToLevel(TOP_LEVEL_EXPAND_DEPTH);
			// 호출 측(PomAdder/드롭)은 등록 직후 저장하지만 파싱은 아직 끝나기 전이라, 반영이 끝난 뒤 한 번 더 저장해 새 pom이 목록에 남게 한다.
			registry.persist();
		});
	}

	/** 뷰가 활성화되면 포커스를 트리에 준다. 사라진 pom 정리는 FS I/O라 지연 실행으로 합친다. */
	@Override
	public void setFocus()
	{
		schedulePrune();
		viewer.getControl().setFocus();
	}

	/** 사라진 pom 정리를 디스플레이 타이머로 위임한다. 연속 포커스는 하나의 실행으로 합친다. */
	private void schedulePrune()
	{
		if (pendingPrune != null)
			viewer.getControl().getDisplay().timerExec(-1, pendingPrune);
		pendingPrune = () -> {
			pendingPrune = null;
			pruneMissingPoms();
		};
		viewer.getControl().getDisplay().timerExec(PRUNE_DELAY_MS, pendingPrune);
	}
}
