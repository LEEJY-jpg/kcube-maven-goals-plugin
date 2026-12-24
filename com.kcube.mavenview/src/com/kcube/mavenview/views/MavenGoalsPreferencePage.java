package com.kcube.mavenview.views;

import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.jface.preference.BooleanFieldEditor;
import org.eclipse.jface.preference.DirectoryFieldEditor;
import org.eclipse.jface.preference.FieldEditorPreferencePage;
import org.eclipse.jface.preference.FileFieldEditor;
import org.eclipse.jface.preference.StringFieldEditor;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.eclipse.ui.preferences.ScopedPreferenceStore;

import com.kcube.mavenview.Messages;
import com.kcube.mavenview.services.MavenSettings;

/** Preferences > Maven > Maven Goals 설정 페이지. 값은 {@link MavenSettings}가 읽는다. */
public final class MavenGoalsPreferencePage extends FieldEditorPreferencePage implements IWorkbenchPreferencePage
{
	static final String ID = "com.kcube.mavenview.preferences";

	public MavenGoalsPreferencePage()
	{
		super(GRID);
	}

	@Override
	public void init(IWorkbench workbench)
	{
		ScopedPreferenceStore store = new ScopedPreferenceStore(InstanceScope.INSTANCE, MavenSettings.NODE);
		store.setDefault(MavenSettings.USE_WRAPPER, true);
		store.setDefault(MavenSettings.NOTIFY, true);
		store.setDefault(MavenSettings.REFRESH, true);
		setPreferenceStore(store);
		setDescription(Messages.get("prefs.description"));
	}

	/** 빈 값은 "자동"을 뜻하므로 경로 입력란은 비워 둘 수 있다. 값이 있으면 존재하는 파일/폴더인지 JFace가 검사한다. */
	@Override
	protected void createFieldEditors()
	{
		FileFieldEditor maven = new FileFieldEditor(
			MavenSettings.MAVEN_EXECUTABLE,
			Messages.get("prefs.maven"),
			getFieldEditorParent());
		maven.setEmptyStringAllowed(true);
		maven.getLabelControl(getFieldEditorParent()).setToolTipText(Messages.get("prefs.maven.tooltip"));
		addField(maven);

		DirectoryFieldEditor javaHome = new DirectoryFieldEditor(
			MavenSettings.JAVA_HOME,
			Messages.get("prefs.javaHome"),
			getFieldEditorParent());
		javaHome.setEmptyStringAllowed(true);
		javaHome.getLabelControl(getFieldEditorParent()).setToolTipText(Messages.get("prefs.javaHome.tooltip"));
		addField(javaHome);

		addField(new BooleanFieldEditor(
			MavenSettings.USE_WRAPPER,
			Messages.get("prefs.useWrapper"),
			getFieldEditorParent()));

		StringFieldEditor args = new StringFieldEditor(
			MavenSettings.DEFAULT_ARGS,
			Messages.get("prefs.defaultArgs"),
			getFieldEditorParent());
		args.getLabelControl(getFieldEditorParent()).setToolTipText(Messages.get("prefs.defaultArgs.tooltip"));
		addField(args);

		addField(new BooleanFieldEditor(
			MavenSettings.NOTIFY,
			Messages.get("prefs.notify"),
			getFieldEditorParent()));

		addField(new BooleanFieldEditor(
			MavenSettings.REFRESH,
			Messages.get("prefs.refresh"),
			getFieldEditorParent()));

		addField(new BooleanFieldEditor(
			MavenSettings.OPEN_TESTS,
			Messages.get("prefs.openTests"),
			getFieldEditorParent()));
	}
}
