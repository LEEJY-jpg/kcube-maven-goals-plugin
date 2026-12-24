package com.kcube.mavenview.services;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/**
 * 즐겨찾기/최근 실행 목록을 담는 workspace 전용 파일.
 * <p>
 * workspace preference에 저장하면 Eclipse의 "Switch Workspace > Copy Settings"가 preference를 통째로 복사해 다른 workspace의 목록이
 * 따라온다. 그래서 복사 대상이 아닌 플러그인 state 폴더({@code .metadata/.plugins/com.kcube.mavenview})에 저장한다.
 */
final class HistoryStore
{
	private static final String KEY_FAVORITES = "favoriteGoals";
	private static final String KEY_FAVORITE_NAMES = "favoriteNames";
	private static final String KEY_RECENT = "recentGoals";
	/** Eclipse workspace 루트임을 알려주는 폴더 이름. */
	private static final String METADATA_DIR = ".metadata";

	private final Path file;

	/** @param file 목록을 저장할 파일 */
	HistoryStore(Path file)
	{
		this.file = file;
	}

	/** 저장된 파일이 있는지 여부. */
	boolean exists()
	{
		return Files.isRegularFile(file);
	}

	/** 파일을 읽어 history에 채운다. 파일이 없으면 빈 목록이 된다. */
	void load(GoalHistory history) throws IOException
	{
		Properties props = new Properties();
		if (exists())
		{
			try (InputStream in = Files.newInputStream(file))
			{
				props.load(in);
			}
		}
		history.load(props.getProperty(KEY_FAVORITES, ""), props.getProperty(KEY_RECENT, ""));
		history.loadNames(props.getProperty(KEY_FAVORITE_NAMES, ""));
	}

	/** 목록을 저장한다. 쓰다가 중단돼도 기존 파일이 깨지지 않게 임시 파일에 쓴 뒤 바꿔치기한다. */
	void save(GoalHistory history) throws IOException
	{
		Properties props = new Properties();
		props.setProperty(KEY_FAVORITES, history.serializeFavorites());
		props.setProperty(KEY_FAVORITE_NAMES, history.serializeNames());
		props.setProperty(KEY_RECENT, history.serializeRecents());
		Files.createDirectories(file.getParent());
		Path temp = file.resolveSibling(file.getFileName() + ".tmp");
		try (OutputStream out = Files.newOutputStream(temp))
		{
			props.store(out, null);
		}
		Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
	}

	/**
	 * pom.xml이 현재 workspace가 아닌 다른 Eclipse workspace 폴더 안에 있는지 확인한다. 어느 workspace에도 속하지 않는 경로(예: git 폴더)는
	 * false다. 예전 preference에 복사돼 들어온 다른 workspace 항목을 걸러낼 때 쓴다.
	 *
	 * @param pomPath pom.xml 경로
	 * @param workspaceRoot 현재 workspace 폴더
	 */
	static boolean inOtherWorkspace(String pomPath, File workspaceRoot)
	{
		File current = canonical(workspaceRoot);
		for (File dir = canonical(new File(pomPath)).getParentFile(); dir != null; dir = dir.getParentFile())
		{
			if (dir.equals(current))
				return false;
			if (new File(dir, METADATA_DIR).isDirectory())
				return true;
		}
		return false;
	}

	/** 정규 경로의 파일. 정규화에 실패하면 절대 경로를 쓴다. */
	private static File canonical(File file)
	{
		try
		{
			return file.getCanonicalFile();
		}
		catch (IOException e)
		{
			return file.getAbsoluteFile();
		}
	}
}
