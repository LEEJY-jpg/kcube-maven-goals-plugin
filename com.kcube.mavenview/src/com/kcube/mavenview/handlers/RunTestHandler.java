package com.kcube.mavenview.handlers;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.handlers.HandlerUtil;

import com.kcube.mavenview.views.MavenGoalsView;

/** Java 편집기의 커서 위치에 있는 테스트 메서드나 클래스를 Maven으로 실행하는 핸들러(단축키와 편집기 우클릭 메뉴). */
public final class RunTestHandler extends AbstractHandler
{
	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException
	{
		IEditorPart editor = HandlerUtil.getActiveEditor(event);
		IWorkbenchPage page = HandlerUtil.getActiveWorkbenchWindowChecked(event).getActivePage();
		if (page == null || editor == null)
			return null;
		try
		{
			if (page.showView(MavenGoalsView.ID, null, IWorkbenchPage.VIEW_CREATE) instanceof MavenGoalsView view)
				view.runTest(editor);
		}
		catch (PartInitException e)
		{
			throw new ExecutionException("Cannot open the Maven Goals view", e);
		}
		return null;
	}
}
