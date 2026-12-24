package com.kcube.mavenview.views;

import java.io.File;
import java.util.List;

import org.eclipse.core.filesystem.EFS;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.swt.program.Program;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.ide.IDE;
import org.eclipse.ui.part.MultiPageEditorPart;
import org.eclipse.ui.texteditor.ITextEditor;

import com.kcube.mavenview.Messages;
import com.kcube.mavenview.model.MavenGoal;
import com.kcube.mavenview.services.PluginLog;
import com.kcube.mavenview.services.PomLocator;

/** 노드가 속한 pom.xml을 편집기로, 그 폴더를 파일 관리자나 터미널로 연다. */
final class PomOpener
{
	private PomOpener()
	{
	}

	/** pom.xml을 편집기로 열고, 플러그인/execution 노드면 선언된 줄로 이동한다. */
	static void openPom(IWorkbenchPage page, MavenGoal node)
	{
		File pom = node.resolvePomFile();
		if (pom == null)
			return;
		try
		{
			IEditorPart editor = open(page, pom);
			int line = PomLocator.lineOf(node);
			if (line > 0)
				reveal(editor, line);
		}
		catch (Exception e)
		{
			failed(page, pom, e);
		}
	}

	/** 소스 파일을 편집기로 열고 해당 줄로 이동한다. */
	static void openSource(IWorkbenchPage page, File file, int line)
	{
		try
		{
			reveal(open(page, file), line);
		}
		catch (Exception e)
		{
			failed(page, file, e);
		}
	}

	/** 워크스페이스에 있는 pom이면 워크스페이스 파일로(m2e 기능이 동작하도록), 아니면 외부 파일로 연다. */
	private static IEditorPart open(IWorkbenchPage page, File pom) throws Exception
	{
		IFile best = null;
		for (IFile f : ResourcesPlugin.getWorkspace().getRoot().findFilesForLocationURI(pom.toURI()))
		{
			// 멀티 모듈은 같은 파일이 부모와 모듈 프로젝트 양쪽에서 보인다. 경로가 가장 짧은 쪽이 그 모듈 자신의 프로젝트다.
			if (f.isAccessible() && (best == null || f.getFullPath().segmentCount() < best.getFullPath().segmentCount()))
				best = f;
		}
		return best != null
			? IDE.openEditor(page, best)
			: IDE.openEditorOnFileStore(page, EFS.getStore(pom.toURI()));
	}

	/** 편집기를 해당 줄로 옮긴다. m2e POM 편집기처럼 여러 페이지면 소스 페이지를 앞으로 꺼낸다. 텍스트 편집기가 아니면 아무것도 하지 않는다. */
	private static void reveal(IEditorPart editor, int line) throws BadLocationException
	{
		ITextEditor text = editor instanceof ITextEditor t ? t : null;
		if (editor instanceof MultiPageEditorPart multi)
		{
			for (IEditorPart part : multi.findEditors(multi.getEditorInput()))
			{
				if (part instanceof ITextEditor t)
				{
					multi.setActiveEditor(part);
					text = t;
					break;
				}
			}
		}
		if (text == null)
			return;
		IDocument document = text.getDocumentProvider().getDocument(text.getEditorInput());
		// 편집기에 저장하지 않은 수정이 있으면 줄 수가 디스크의 파일과 다를 수 있다.
		if (document != null && line <= document.getNumberOfLines())
			text.selectAndReveal(document.getLineOffset(line - 1), document.getLineLength(line - 1));
	}

	/** pom.xml이 있는 폴더를 파일 관리자(Finder/탐색기)로 연다. */
	static void openFolder(IWorkbenchPage page, MavenGoal node)
	{
		File pom = node.resolvePomFile();
		if (pom != null && !Program.launch(pom.getAbsoluteFile().getParent()))
			failed(page, pom.getAbsoluteFile().getParentFile(), null);
	}

	/** pom.xml이 있는 폴더에서 운영체제의 기본 터미널을 연다. */
	static void openTerminal(IWorkbenchPage page, MavenGoal node)
	{
		File pom = node.resolvePomFile();
		if (pom == null)
			return;
		File dir = pom.getAbsoluteFile().getParentFile();
		try
		{
			new ProcessBuilder(terminalCommand(System.getProperty("os.name", ""), dir)).directory(dir).start();
		}
		catch (Exception e)
		{
			failed(page, dir, e);
		}
	}

	/** 운영체제별 터미널 실행 명령. macOS 외에는 프로세스의 작업 디렉터리가 터미널의 시작 위치가 된다. */
	static List<String> terminalCommand(String osName, File dir)
	{
		String os = osName.toLowerCase(java.util.Locale.ROOT);
		if (os.contains("mac"))
			return List.of("open", "-a", "Terminal", dir.getPath());
		if (os.contains("win"))
			return List.of("cmd.exe", "/c", "start", "cmd.exe");
		return List.of("x-terminal-emulator");
	}

	private static void failed(IWorkbenchPage page, File target, Exception e)
	{
		PluginLog.log(IStatus.WARNING, "Cannot open " + target, e);
		MessageDialog.openError(
			page.getWorkbenchWindow().getShell(),
			Messages.get("open.failed.title"),
			Messages.get("open.failed.message", target));
	}
}
