package com.kcube.mavenview.handlers;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.handlers.HandlerUtil;

import com.kcube.mavenview.views.MavenGoalsView;

/** 마지막으로 실행한 goal을 다시 실행하는 핸들러(단축키와 뷰 메뉴). */
public final class RunLastHandler extends AbstractHandler
{
	/** 최근 실행 목록은 뷰가 갖고 있으므로, 뷰가 닫혀 있으면 연다. 편집하던 곳의 포커스는 옮기지 않는다. */
	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException
	{
		IWorkbenchPage page = HandlerUtil.getActiveWorkbenchWindowChecked(event).getActivePage();
		if (page == null)
			return null;
		try
		{
			if (page.showView(MavenGoalsView.ID, null, IWorkbenchPage.VIEW_CREATE) instanceof MavenGoalsView view)
				view.runLast();
		}
		catch (PartInitException e)
		{
			throw new ExecutionException("Cannot open the Maven Goals view", e);
		}
		return null;
	}
}
