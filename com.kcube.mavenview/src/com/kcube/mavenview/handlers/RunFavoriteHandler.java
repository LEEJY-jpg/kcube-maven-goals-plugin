package com.kcube.mavenview.handlers;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.handlers.HandlerUtil;

import com.kcube.mavenview.views.MavenGoalsView;

/** 번호로 즐겨찾기를 실행하는 핸들러(Alt+Shift+1~9). */
public final class RunFavoriteHandler extends AbstractHandler
{
	private static final String NUMBER = "com.kcube.mavenview.commands.runFavorite.number";

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException
	{
		IWorkbenchPage page = HandlerUtil.getActiveWorkbenchWindowChecked(event).getActivePage();
		String number = event.getParameter(NUMBER);
		if (page == null || number == null)
			return null;
		try
		{
			if (page.showView(MavenGoalsView.ID, null, IWorkbenchPage.VIEW_CREATE) instanceof MavenGoalsView view)
				view.runFavorite(Integer.parseInt(number));
		}
		catch (PartInitException e)
		{
			throw new ExecutionException("Cannot open the Maven Goals view", e);
		}
		return null;
	}
}
