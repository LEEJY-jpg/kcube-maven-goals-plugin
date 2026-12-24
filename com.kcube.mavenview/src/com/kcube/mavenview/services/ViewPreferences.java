package com.kcube.mavenview.services;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;

import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.osgi.framework.FrameworkUtil;

/** 뷰 설정을 workspace별로 저장/복원한다. 실행 방식과 실행 옵션은 preference에, 즐겨찾기/최근 실행은 {@link HistoryStore} 파일에 둔다. */
public final class ViewPreferences
{
	private static final String PREFS_NODE = "com.kcube.mavenview";
	private static final String PREF_USE_EXTERNAL_MVN = "useExternalMvn";
	private static final String PREF_EFFECTIVE_POM = "effectivePom";
	/** 즐겨찾기/최근 실행을 저장하는 파일 이름. */
	private static final String HISTORY_FILE = "history.properties";
	/** 체크한 프로파일을 저장하는 파일 이름. */
	private static final String PROFILES_FILE = "profiles.properties";
	/** 예전 버전이 즐겨찾기/최근 실행을 저장하던 preference 키(이전용). */
	private static final String PREF_FAVORITES = "favoriteGoals";
	private static final String PREF_FAVORITE_NAMES = "favoriteNames";
	private static final String PREF_RECENT = "recentGoals";
	private static final String PREF_OPT_SKIP_TESTS = "runOptions.skipTests";
	private static final String PREF_OPT_OFFLINE = "runOptions.offline";
	private static final String PREF_OPT_UPDATE = "runOptions.updateSnapshots";
	private static final String PREF_OPT_PROFILES = "runOptions.profiles";
	private static final String PREF_OPT_EXTRA = "runOptions.extraArgs";

	private ViewPreferences()
	{
	}

	private static IEclipsePreferences node()
	{
		return InstanceScope.INSTANCE.getNode(PREFS_NODE);
	}

	private static void flush(IEclipsePreferences prefs, String what)
	{
		try
		{
			prefs.flush();
		}
		catch (Exception e)
		{
			PluginLog.log(IStatus.WARNING, "Failed to persist " + what, e);
		}
	}

	/** true면 외부 mvn, false면 Eclipse 내장 Maven으로 실행한다. */
	public static boolean useExternalMvn()
	{
		return node().getBoolean(PREF_USE_EXTERNAL_MVN, false);
	}

	public static void setUseExternalMvn(boolean value)
	{
		IEclipsePreferences prefs = node();
		prefs.putBoolean(PREF_USE_EXTERNAL_MVN, value);
		flush(prefs, "mvn execution mode");
	}

	/** true면 부모 POM 등에서 물려받은 플러그인까지(Effective POM), false면 pom.xml에 선언된 플러그인만 보여 준다. */
	public static boolean effectivePom()
	{
		return node().getBoolean(PREF_EFFECTIVE_POM, false);
	}

	public static void setEffectivePom(boolean value)
	{
		IEclipsePreferences prefs = node();
		prefs.putBoolean(PREF_EFFECTIVE_POM, value);
		flush(prefs, "effective POM option");
	}

	/** 이 workspace 전용 즐겨찾기/최근 실행 파일(플러그인 state 폴더). */
	private static HistoryStore historyStore()
	{
		return new HistoryStore(stateFile(HISTORY_FILE));
	}

	/** 플러그인 state 폴더의 파일. preference와 달리 workspace 설정을 복사할 때 따라가지 않는다. */
	private static Path stateFile(String name)
	{
		return Platform.getStateLocation(FrameworkUtil.getBundle(ViewPreferences.class)).append(name).toFile().toPath();
	}

	/** 이 workspace에서 체크한 프로파일을 읽는다. */
	public static ProfileSelection loadProfiles()
	{
		ProfileSelection selection = new ProfileSelection();
		try
		{
			selection.load(stateFile(PROFILES_FILE));
		}
		catch (Exception e)
		{
			PluginLog.log(IStatus.WARNING, "Failed to load the checked profiles", e);
		}
		return selection;
	}

	public static void saveProfiles(ProfileSelection selection)
	{
		try
		{
			selection.save(stateFile(PROFILES_FILE));
		}
		catch (Exception e)
		{
			PluginLog.log(IStatus.WARNING, "Failed to persist the checked profiles", e);
		}
	}

	/** 이 workspace의 즐겨찾기/최근 실행 목록을 읽어 history에 채운다. 예전 버전이 preference에 저장한 목록은 처음 한 번 옮겨 온다. */
	public static void loadHistory(GoalHistory history)
	{
		try
		{
			HistoryStore store = historyStore();
			if (store.exists())
				store.load(history);
			else
				migrateHistory(history, store);
		}
		catch (Exception e)
		{
			PluginLog.log(IStatus.WARNING, "Failed to load favorites/recent goals", e);
		}
	}

	/**
	 * 예전 preference 값을 전용 파일로 옮긴다. 설정 복사로 딸려 온 다른 workspace의 항목은 버린다. 옮긴 값은 preference에서 지워 이후 만드는
	 * workspace로 다시 복사되지 않게 한다.
	 */
	private static void migrateHistory(GoalHistory history, HistoryStore store) throws IOException
	{
		IEclipsePreferences prefs = node();
		String favorites = prefs.get(PREF_FAVORITES, "");
		String recents = prefs.get(PREF_RECENT, "");
		history.load(favorites, recents);
		history.loadNames(prefs.get(PREF_FAVORITE_NAMES, ""));
		if (favorites.isEmpty() && recents.isEmpty())
			return;
		File workspace = Platform.getLocation().toFile();
		history.prune(pom -> !HistoryStore.inOtherWorkspace(pom, workspace));
		store.save(history);
		prefs.remove(PREF_FAVORITES);
		prefs.remove(PREF_FAVORITE_NAMES);
		prefs.remove(PREF_RECENT);
		flush(prefs, "favorites/recent goals migration");
	}

	/** 즐겨찾기/최근 실행 목록을 이 workspace 전용 파일에 저장한다. */
	public static void saveHistory(GoalHistory history)
	{
		try
		{
			historyStore().save(history);
		}
		catch (Exception e)
		{
			PluginLog.log(IStatus.WARNING, "Failed to persist favorites/recent goals", e);
		}
	}

	/** 마지막으로 사용한 실행 옵션. */
	public static RunOptions loadRunOptions()
	{
		IEclipsePreferences prefs = node();
		return new RunOptions(
			prefs.getBoolean(PREF_OPT_SKIP_TESTS, false),
			prefs.getBoolean(PREF_OPT_OFFLINE, false),
			prefs.getBoolean(PREF_OPT_UPDATE, false),
			prefs.get(PREF_OPT_PROFILES, ""),
			prefs.get(PREF_OPT_EXTRA, ""));
	}

	public static void saveRunOptions(RunOptions options)
	{
		IEclipsePreferences prefs = node();
		prefs.putBoolean(PREF_OPT_SKIP_TESTS, options.skipTests());
		prefs.putBoolean(PREF_OPT_OFFLINE, options.offline());
		prefs.putBoolean(PREF_OPT_UPDATE, options.updateSnapshots());
		prefs.put(PREF_OPT_PROFILES, options.profiles());
		prefs.put(PREF_OPT_EXTRA, options.extraArgs());
		flush(prefs, "run options");
	}
}
