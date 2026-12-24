package com.kcube.mavenview.services;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.Deque;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamReader;

import org.eclipse.core.runtime.IStatus;

import com.kcube.mavenview.model.MavenGoal;

/** 트리 노드가 pom.xml의 몇 번째 줄에 선언돼 있는지 찾는다. 편집기에서 그 위치로 이동할 때 쓴다. */
public final class PomLocator
{
	private static final String PLUGIN_PATH = "/project/build/plugins/plugin";
	private static final String PROFILE_PLUGIN_PATH = "/project/profiles/profile/build/plugins/plugin";

	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private PomLocator()
	{
	}

	/**
	 * 플러그인 노드는 {@code <plugin>} 줄, execution 노드는 해당 {@code <execution>} 줄(id가 없거나 못 찾으면 {@code <plugin>} 줄)의
	 * 번호(1부터)를 반환한다. 그 외 노드이거나 pom에 선언이 없으면(packaging 때문에 표시된 플러그인 등) 0.
	 */
	public static int lineOf(MavenGoal node)
	{
		MavenGoal plugin = node.getType() == MavenGoal.Type.EXECUTION ? node.getParent() : node;
		File pom = node.resolvePomFile();
		if (pom == null || plugin == null || plugin.getType() != MavenGoal.Type.PLUGIN || plugin.getArguments().length < 2)
			return 0;
		String goal = node == plugin ? null : node.getGoal();
		int at = goal == null ? -1 : goal.indexOf('@');
		String[] ga = plugin.getArguments();
		try
		{
			return find(pom, ga[0], ga[1], at < 0 ? null : goal.substring(at + 1));
		}
		catch (Exception e)
		{
			PluginLog.log(IStatus.WARNING, "Cannot locate " + node.getName() + " in " + pom, e);
			return 0;
		}
	}

	/** pom을 앞에서부터 읽으며 group:artifact 플러그인(executionId가 있으면 그 execution)의 줄 번호를 찾는다. */
	private static int find(File pom, String group, String artifact, String executionId) throws Exception
	{
		PomProperties props = PomProperties.of(
			MavenPomParser.newSecureDocumentBuilder().parse(pom).getDocumentElement(),
			pom);
		XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
		factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
		factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);

		int firstPlugin = 0;
		try (InputStream in = new FileInputStream(pom))
		{
			XMLStreamReader r = factory.createXMLStreamReader(in);
			Deque<String> paths = new ArrayDeque<>();
			paths.push("");
			String pluginPath = null;
			int pluginLine = 0;
			int executionLine = 0;
			int matchedExecution = 0;
			String g = null;
			String a = null;
			StringBuilder text = new StringBuilder();
			while (r.hasNext())
			{
				int event = r.next();
				if (event == XMLStreamConstants.START_ELEMENT)
				{
					String path = paths.peek() + "/" + r.getLocalName();
					paths.push(path);
					text.setLength(0);
					if (path.equals(PLUGIN_PATH) || path.equals(PROFILE_PLUGIN_PATH))
					{
						pluginPath = path;
						pluginLine = r.getLocation().getLineNumber();
						matchedExecution = 0;
						g = null;
						a = null;
					}
					else if (pluginPath != null && path.equals(pluginPath + "/executions/execution"))
					{
						executionLine = r.getLocation().getLineNumber();
					}
				}
				else if (event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA)
				{
					text.append(r.getText());
				}
				else if (event == XMLStreamConstants.END_ELEMENT)
				{
					String path = paths.pop();
					if (pluginPath == null)
						continue;
					String value = props.resolve(text.toString().trim());
					if (path.equals(pluginPath + "/groupId"))
						g = value;
					else if (path.equals(pluginPath + "/artifactId"))
						a = value;
					else if (path.equals(pluginPath + "/executions/execution/id") && value.equals(executionId))
						matchedExecution = executionLine;
					else if (path.equals(pluginPath))
					{
						pluginPath = null;
						if (artifact.equals(a) && group.equals(g == null ? MavenPomParser.DEFAULT_GROUP : g))
						{
							// 같은 플러그인이 프로파일에도 있을 수 있으므로, 찾는 execution이 없으면 다음 선언까지 더 본다.
							if (executionId == null)
								return pluginLine;
							if (matchedExecution > 0)
								return matchedExecution;
							if (firstPlugin == 0)
								firstPlugin = pluginLine;
						}
					}
				}
			}
		}
		return firstPlugin;
	}
}
