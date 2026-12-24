package com.kcube.mavenview.views;

import java.io.File;

import org.eclipse.core.runtime.Adapters;
import org.eclipse.jdt.core.IAnnotation;
import org.eclipse.jdt.core.ICompilationUnit;
import org.eclipse.jdt.core.IJavaElement;
import org.eclipse.jdt.core.IMethod;
import org.eclipse.jdt.core.IType;
import org.eclipse.jdt.core.JavaModelException;
import org.eclipse.jface.text.ITextSelection;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.texteditor.ITextEditor;

import com.kcube.mavenview.services.TestSelector;

/**
 * Java 편집기의 커서 위치에 있는 테스트.
 *
 * @param file 소스 파일
 * @param className 전체 클래스 이름. 중첩 클래스는 {@code Outer$Inner}
 * @param method 커서가 테스트 메서드 안에 있으면 그 이름, 아니면 null(클래스 전체)
 */
record EditorTest(File file, String className, String method)
{
	/** 편집기의 커서 위치에서 테스트를 찾는다. Java 편집기가 아니거나 테스트 클래스가 아니면 null. */
	static EditorTest at(IEditorPart part) throws JavaModelException
	{
		ITextEditor editor = Adapters.adapt(part, ITextEditor.class);
		if (editor == null
			|| !(Adapters.adapt(editor.getEditorInput(), IJavaElement.class) instanceof ICompilationUnit unit)
			|| unit.getResource() == null
			|| unit.getResource().getLocation() == null)
			return null;
		IJavaElement element = editor.getSelectionProvider().getSelection() instanceof ITextSelection text
			? unit.getElementAt(text.getOffset()) : null;
		IMethod method = null;
		IType type = null;
		// 테스트 메서드 안의 익명 클래스나 람다에 커서가 있어도 그 바깥의 테스트를 찾는다.
		for (IJavaElement e = element; e != null && e != unit; e = e.getParent())
		{
			if (e instanceof IMethod m && isTest(m))
			{
				method = m;
				type = m.getDeclaringType();
			}
			else if (e instanceof IType t && type == null && !t.isAnonymous() && !t.isLocal())
			{
				type = t;
			}
		}
		if (type == null)
			type = unit.findPrimaryType();
		if (type == null || method == null && !mayHaveTests(type))
			return null;
		return new EditorTest(
			unit.getResource().getLocation().toFile(),
			type.getFullyQualifiedName('$'),
			method == null ? null : method.getElementName());
	}

	private static boolean isTest(IMethod method) throws JavaModelException
	{
		for (IAnnotation annotation : method.getAnnotations())
		{
			if (TestSelector.isTestAnnotation(annotation.getElementName()))
				return true;
		}
		// JUnit 3 방식: TestCase를 상속한 클래스의 testXxx()
		return method.getElementName().startsWith("test")
			&& method.getNumberOfParameters() == 0
			&& method.getDeclaringType().getSuperclassName() != null;
	}

	/** 테스트 메서드가 있거나, 상위 클래스에서 물려받았을 수 있는 클래스인지 여부. 확실히 아닌 클래스만 걸러낸다. */
	private static boolean mayHaveTests(IType type) throws JavaModelException
	{
		if (type.getSuperclassName() != null)
			return true;
		for (IMethod method : type.getMethods())
		{
			if (isTest(method))
				return true;
		}
		for (IType nested : type.getTypes())
		{
			if (mayHaveTests(nested))
				return true;
		}
		return false;
	}
}
