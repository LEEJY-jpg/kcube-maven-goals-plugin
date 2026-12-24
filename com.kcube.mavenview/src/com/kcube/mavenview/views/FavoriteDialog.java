package com.kcube.mavenview.views;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

import com.kcube.mavenview.Messages;

/** 즐겨찾기의 이름과 실행할 명령(goal과 옵션)을 정하는 대화상자. 이름은 비워 둘 수 있고, 명령은 있어야 한다. */
final class FavoriteDialog extends Dialog
{
	private String name;
	private String command;
	private Text nameText;
	private Text commandText;

	FavoriteDialog(Shell parent, String name, String command)
	{
		super(parent);
		this.name = name;
		this.command = command;
	}

	@Override
	protected void configureShell(Shell shell)
	{
		super.configureShell(shell);
		shell.setText(Messages.get("favorites.dialog.title"));
	}

	@Override
	protected Control createDialogArea(Composite parent)
	{
		Composite area = (Composite) super.createDialogArea(parent);
		Composite c = new Composite(area, SWT.NONE);
		c.setLayout(new GridLayout(2, false));
		c.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		nameText = text(c, Messages.get("favorites.dialog.name"), name);
		nameText.setMessage(Messages.get("favorites.dialog.name.hint"));
		commandText = text(c, Messages.get("favorites.dialog.command"), command);
		commandText.addModifyListener(e -> updateOk());
		return area;
	}

	private static Text text(Composite parent, String label, String value)
	{
		new Label(parent, SWT.NONE).setText(label);
		Text t = new Text(parent, SWT.BORDER);
		GridData gd = new GridData(SWT.FILL, SWT.CENTER, true, false);
		gd.widthHint = 400;
		t.setLayoutData(gd);
		t.setText(value);
		return t;
	}

	@Override
	protected void createButtonsForButtonBar(Composite parent)
	{
		super.createButtonsForButtonBar(parent);
		updateOk();
	}

	private void updateOk()
	{
		getButton(IDialogConstants.OK_ID).setEnabled(!commandText.getText().isBlank());
	}

	@Override
	protected void okPressed()
	{
		name = nameText.getText();
		command = commandText.getText();
		super.okPressed();
	}

	String name()
	{
		return name;
	}

	String command()
	{
		return command;
	}
}
