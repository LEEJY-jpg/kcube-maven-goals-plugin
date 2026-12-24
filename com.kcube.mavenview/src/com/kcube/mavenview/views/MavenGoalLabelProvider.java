package com.kcube.mavenview.views;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.function.UnaryOperator;

import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.jface.viewers.StyledCellLabelProvider;
import org.eclipse.jface.viewers.ViewerCell;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;

import com.kcube.mavenview.Messages;
import com.kcube.mavenview.handlers.FavoriteNumbers;
import com.kcube.mavenview.model.MavenGoal;
import com.kcube.mavenview.services.BuildLog;
import com.kcube.mavenview.services.BuildStatus;
import com.kcube.mavenview.services.GoalDescriptions;
import com.kcube.mavenview.services.GoalHistory;
import com.kcube.mavenview.services.GoalLabels;
import com.kcube.mavenview.services.ProfileSelection;

/**
 * 트리 노드의 표시 텍스트/글꼴/툴팁. 플러그인 항목은 getArguments()에 [groupId, artifactId]를 담고 있고,
 * 긴 org.apache.maven.plugins:... 형태의 id도 읽기 쉽도록 artifactId만 (굵게) 표시한다. 툴팁은 뷰에서
 * ColumnViewerToolTipSupport 를 켜야 표시된다.
 */
final class MavenGoalLabelProvider extends StyledCellLabelProvider
{
	/** 상태 표시 색. 밝은 테마와 어두운 테마 양쪽에서 읽히는 중간 밝기를 쓴다. */
	private static final Color GREEN = new Color(46, 150, 67);
	private static final Color RED = new Color(218, 54, 51);
	private static final Color BLUE = new Color(56, 132, 214);
	private static final Color GRAY = new Color(128, 128, 128);
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

	private final Font boldFont = JFaceResources.getFontRegistry().getBold(JFaceResources.DEFAULT_FONT);
	/** 즐겨찾기 여부 판정기. 즐겨찾기 노드에는 별 표시를 붙인다. */
	private final Predicate<MavenGoal> favorite;

	/** 즐겨찾기 그룹의 pom 경로를 프로젝트 표시 이름으로 바꾸는 함수. */
	private final UnaryOperator<String> projectLabel;

	/** 즐겨찾기 항목에 사용자가 붙인 이름을 찾는 함수. 이름이 없으면 null을 돌려준다. */
	private final UnaryOperator<String> favoriteName;

	/** 즐겨찾기 항목의 번호(1부터)를 찾는 함수. */
	private final ToIntFunction<String> favoriteNumber;

	/** 노드에 표시할 빌드를 찾는 함수. 실행한 적이 없으면 null을 돌려준다. */
	private final Function<Object, BuildStatus.Run> build;

	/** 체크한 프로파일. */
	private final ProfileSelection profiles;

	/**
	 * @param favorite 노드가 즐겨찾기인지 알려주는 함수
	 * @param projectLabel 즐겨찾기 그룹(pom 경로)의 표시 이름을 만드는 함수
	 * @param favoriteName 즐겨찾기 항목에 붙인 이름을 찾는 함수(없으면 null)
	 * @param favoriteNumber 즐겨찾기 항목의 번호(1부터)를 찾는 함수
	 * @param build 노드에 표시할 빌드를 찾는 함수(없으면 null)
	 * @param profiles 체크한 프로파일
	 */
	MavenGoalLabelProvider(
		Predicate<MavenGoal> favorite,
		UnaryOperator<String> projectLabel,
		UnaryOperator<String> favoriteName,
		ToIntFunction<String> favoriteNumber,
		Function<Object, BuildStatus.Run> build,
		ProfileSelection profiles)
	{
		this.favorite = favorite;
		this.projectLabel = projectLabel;
		this.favoriteName = favoriteName;
		this.favoriteNumber = favoriteNumber;
		this.build = build;
		this.profiles = profiles;
	}

	/** 이름 뒤에 적용될 프로파일(프로젝트 노드)과 마지막 빌드의 상태를 색으로 구분해 붙인다. */
	@Override
	public void update(ViewerCell cell)
	{
		Object element = cell.getElement();
		List<StyleRange> styles = new ArrayList<>();
		String newText = label(element, styles);
		StyleRange[] newStyles = styles.toArray(new StyleRange[0]);
		StyleRange[] oldStyles = cell.getStyleRanges();
		// 글자가 바뀌면 setText가 항목을 다시 그린다. 글자는 그대로이고 색만 바뀔 때만 직접 다시 그리게 한다.
		boolean styleOnly = newText.equals(cell.getText())
			&& !Arrays.equals(oldStyles == null ? new StyleRange[0] : oldStyles, newStyles);
		cell.setText(newText);
		cell.setStyleRanges(newStyles);
		cell.setFont(getFont(element));
		// super.update는 다시 그릴 영역을 구하려고 항목의 위치를 묻는데, macOS에서는 항목을 만드는 도중에 물으면 그때마다 트리 전체를
		// 다시 읽어 들인다. 항목을 많이 만들 때(전체 펼치기, 다시 파싱) 화면이 멈추므로 꼭 필요할 때만 부른다.
		if (styleOnly)
			super.update(cell);
	}

	/** 노드에 지금 표시해야 할 글자 전체(프로파일, 번호, 빌드 상태 포함). 색은 글자가 정해지면 함께 정해진다. */
	String textOf(Object element)
	{
		return label(element, new ArrayList<>());
	}

	/** 표시할 글자를 만들고, 색을 입힐 부분을 styles에 담는다. */
	private String label(Object element, List<StyleRange> styles)
	{
		StringBuilder text = new StringBuilder(getText(element));
		if (element instanceof MavenGoal g && g.getType() == MavenGoal.Type.PROJECT)
		{
			List<String> active = profiles.activeFor(g);
			if (!active.isEmpty())
				append(text, styles, "[" + String.join(", ", active) + "]", GRAY);
		}
		if (element instanceof FavoriteNode f && favoriteNumber.applyAsInt(f.entry()) <= FavoriteNumbers.MAX)
			append(text, styles, "[" + favoriteNumber.applyAsInt(f.entry()) + "]", GRAY);
		BuildStatus.Run run = build.apply(element);
		if (run != null)
			append(text, styles, statusText(run), colorOf(run.state()));
		return text.toString();
	}

	/** 두 칸 띄우고 색을 입힌 글자를 덧붙인다. */
	private static void append(StringBuilder text, List<StyleRange> styles, String suffix, Color color)
	{
		text.append("  ");
		styles.add(new StyleRange(text.length(), suffix.length(), color, null));
		text.append(suffix);
	}

	private static Color colorOf(BuildStatus.State state)
	{
		return switch (state)
		{
			case RUNNING -> BLUE;
			case SUCCESS -> GREEN;
			case FAILURE -> RED;
			case CANCELLED -> GRAY;
		};
	}

	static String statusText(BuildStatus.Run run)
	{
		return switch (run.state())
		{
			case RUNNING -> "\u25b6 " + Messages.get("status.running");
			case SUCCESS -> "\u2714 " + BuildLog.duration(run.elapsed());
			case FAILURE -> "\u2718 " + BuildLog.duration(run.elapsed());
			case CANCELLED -> "\u25a0 " + Messages.get("status.cancelled");
		};
	}

	/** 툴팁에 덧붙일 마지막 빌드 설명(시각, 걸린 시간, 명령). 프로젝트 노드에서는 어떤 goal의 결과인지 이것으로 알 수 있다. */
	private static String statusTip(BuildStatus.Run run)
	{
		String key = "status.tooltip." + run.state().name().toLowerCase(java.util.Locale.ROOT);
		String startedAt = TIME.format(Instant.ofEpochMilli(run.startedAt()).atZone(ZoneId.systemDefault()));
		return Messages.get(key, startedAt, BuildLog.duration(run.elapsed())) + "\n  mvn " + run.command()
			+ (run.resumeFrom() == null ? "" : "\n" + Messages.get("status.resume", run.resumeFrom()));
	}

	/** 플러그인 노드는 artifactId만, 그 외 노드는 이름을 그대로 표시한다. */
	private String getText(Object element)
	{
		if (element == FavoriteNode.Folder.INSTANCE)
			return "★ " + Messages.get("favorites.node");
		if (element instanceof FavoriteNode f)
		{
			String name = favoriteName.apply(f.entry());
			return name != null ? name : GoalLabels.shorten(GoalHistory.goalOf(f.entry()));
		}
		if (element instanceof FavoriteNode.Group g)
			return projectLabel.apply(g.pom());
		if (element instanceof MavenGoal g && isPluginEntry(g))
			return g.getArguments()[1];
		// 인자가 하나인 "Plugins" 폴더는 Effective POM을 읽지 못했다는 뜻이다(이유는 툴팁).
		if (element instanceof MavenGoal g && g.getType() == MavenGoal.Type.PLUGIN && g.getArguments().length == 1)
			return g.getName() + " \u26a0";
		if (element instanceof MavenGoal g && g.getType() == MavenGoal.Type.PROFILE)
			return (profiles.isChecked(g) ? "\u2611 " : "\u2610 ") + g.getName();
		if (element instanceof MavenGoal g && favorite.test(g))
			return "★ " + g.getName();
		return element.toString();
	}

	/** 플러그인 노드는 굵은 글꼴을, 그 외 노드는 기본 글꼴(null)을 사용한다. */
	private Font getFont(Object element)
	{
		return element instanceof MavenGoal g && isPluginEntry(g) ? boldFont : null;
	}

	/** 마우스를 올렸을 때 보여 줄 노드 설명(phase/goal의 기능, 실행 문자열 등). */
	@Override
	public String getToolTipText(Object element)
	{
		String tip = descriptionOf(element);
		BuildStatus.Run run = build.apply(element);
		if (run == null)
			return tip;
		return tip == null ? statusTip(run) : tip + "\n" + statusTip(run);
	}

	private String descriptionOf(Object element)
	{
		if (element instanceof FavoriteNode.Group g)
			return g.pom();
		if (element instanceof FavoriteNode f)
		{
			String goals = GoalHistory.goalOf(f.entry());
			String tip = GoalDescriptions.describeEntry(goals, GoalHistory.pomOf(f.entry()));
			// 이름을 붙이면 트리에서 명령이 보이지 않으므로 툴팁에서는 항상 보여 준다.
			boolean hidden = favoriteName.apply(f.entry()) != null && !tip.contains("mvn " + goals);
			return hidden ? "mvn " + goals + "\n" + tip : tip;
		}
		return element instanceof MavenGoal g ? GoalDescriptions.describe(g) : null;
	}

	/** 노드가 [groupId, artifactId]를 가진 개별 플러그인 항목인지 확인한다. */
	private static boolean isPluginEntry(MavenGoal g)
	{
		return g.getType() == MavenGoal.Type.PLUGIN && g.getArguments().length == 2;
	}
}
