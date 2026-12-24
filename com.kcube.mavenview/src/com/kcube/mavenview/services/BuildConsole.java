package com.kcube.mavenview.services;

import java.io.File;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.BiConsumer;

import org.eclipse.core.runtime.IStatus;
import org.eclipse.jface.notifications.NotificationPopup;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.console.IHyperlink;
import org.eclipse.ui.console.IPatternMatchListener;
import org.eclipse.ui.console.MessageConsole;
import org.eclipse.ui.console.MessageConsoleStream;
import org.eclipse.ui.console.PatternMatchEvent;
import org.eclipse.ui.console.TextConsole;

import com.kcube.mavenview.services.BuildLog.Kind;

/** 외부 mvn 콘솔의 표현(줄 종류별 색, 컴파일 오류 링크)과 빌드 완료 알림. */
public final class BuildConsole implements AutoCloseable
{
	/** 밝은 테마와 어두운 테마 양쪽에서 읽히는 중간 밝기의 색. */
	private static final Map<Kind, Color> COLORS = new EnumMap<>(Map.of(
		Kind.ERROR, new Color(218, 54, 51),
		Kind.WARNING, new Color(176, 125, 0),
		Kind.SUCCESS, new Color(46, 150, 67)));

	/** 컴파일 오류 링크를 눌렀을 때 파일과 줄을 여는 동작. 편집기는 UI(views) 쪽 일이라 뷰가 등록한다. */
	private static volatile BiConsumer<File, Integer> sourceOpener = (file, line) -> {
	};

	private final Map<Kind, MessageConsoleStream> streams = new EnumMap<>(Kind.class);

	/** 종류별 출력 스트림을 연다. 같은 콘솔의 스트림들은 쓴 순서대로 표시된다. */
	BuildConsole(MessageConsole console)
	{
		for (Kind kind : Kind.values())
			streams.put(kind, console.newMessageStream());
		// 스트림 색은 콘솔을 다시 그리게 하므로 UI 스레드에서 정한다.
		Display.getDefault().syncExec(() -> COLORS.forEach((kind, color) -> streams.get(kind).setColor(color)));
	}

	/** 뷰가 시작될 때 소스 여는 방법을 등록한다. */
	public static void setSourceOpener(BiConsumer<File, Integer> opener)
	{
		sourceOpener = opener;
	}

	/** mvn이 출력한 한 줄을 종류에 맞는 색으로 쓴다. */
	void println(String line)
	{
		println(BuildLog.kindOf(line), line);
	}

	void println(Kind kind, String line)
	{
		streams.get(kind).println(line);
	}

	@Override
	public void close()
	{
		for (MessageConsoleStream stream : streams.values())
		{
			try
			{
				stream.close();
			}
			catch (java.io.IOException e)
			{
				PluginLog.log(IStatus.WARNING, "Failed to close the Maven console", e);
			}
		}
	}

	/** 컴파일 오류의 {@code 파일:[줄,열]}을 누르면 소스로 이동하는 링크로 만든다. 콘솔을 만들 때 한 번만 부른다. */
	static void linkSources(MessageConsole console)
	{
		console.addPatternMatchListener(new IPatternMatchListener()
		{
			private TextConsole target;

			@Override
			public void connect(TextConsole c)
			{
				target = c;
			}

			@Override
			public void disconnect()
			{
				target = null;
			}

			@Override
			public void matchFound(PatternMatchEvent event)
			{
				TextConsole c = target;
				if (c == null)
					return;
				try
				{
					BuildLog.Location at = BuildLog.locationOf(c.getDocument().get(event.getOffset(), event.getLength()));
					if (at != null)
						c.addHyperlink(new SourceLink(at), event.getOffset(), event.getLength());
				}
				catch (BadLocationException e)
				{
					// 그사이 콘솔이 비워졌다. 링크를 걸 글자가 없으므로 무시한다.
				}
			}

			@Override
			public String getPattern()
			{
				return BuildLog.LOCATION_REGEX;
			}

			@Override
			public int getCompilerFlags()
			{
				return 0;
			}

			@Override
			public String getLineQualifier()
			{
				return ":\\[";
			}
		});
	}

	private record SourceLink(BuildLog.Location at) implements IHyperlink
	{
		@Override
		public void linkEntered()
		{
		}

		@Override
		public void linkExited()
		{
		}

		@Override
		public void linkActivated()
		{
			sourceOpener.accept(new File(at.path()), at.line());
		}
	}

	/** 화면 구석에 잠시 떴다 사라지는 알림을 띄운다. 어느 스레드에서 불러도 된다. */
	static void notify(String title, String text)
	{
		Display display = Display.getDefault();
		if (display.isDisposed())
			return;
		display.asyncExec(() -> NotificationPopup.forDisplay(display).title(title, true).text(text).open());
	}
}
