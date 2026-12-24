package com.kcube.mavenview.services;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.jdt.launching.IVMInstall;
import org.eclipse.jdt.launching.IVMInstallType;
import org.eclipse.jdt.launching.JavaRuntime;
import org.eclipse.jdt.launching.VMStandin;

/** 설정의 JAVA_HOME을 내장 Maven 런치가 쓸 Eclipse JRE로 바꾼다. */
final class EmbeddedJre
{
	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private EmbeddedJre()
	{
	}

	/**
	 * 폴더에 해당하는 JRE의 컨테이너 경로(런치 설정에 넣는 값). Eclipse의 Installed JREs에 없으면 등록한다. 런치는 등록된 JRE만 쓸 수 있기 때문이다.
	 *
	 * @throws CoreException JDK/JRE 폴더가 아닐 때
	 */
	static synchronized String containerPath(String javaHome) throws CoreException
	{
		File home = new File(javaHome);
		String key = PomRegistry.key(home);
		List<String> names = new ArrayList<>();
		for (IVMInstallType type : JavaRuntime.getVMInstallTypes())
		{
			for (IVMInstall vm : type.getVMInstalls())
			{
				if (vm.getInstallLocation() != null && PomRegistry.key(vm.getInstallLocation()).equals(key))
					return JavaRuntime.newJREContainerPath(vm).toPortableString();
				names.add(vm.getName());
			}
		}
		return JavaRuntime.newJREContainerPath(register(home, names)).toPortableString();
	}

	private static IVMInstall register(File home, List<String> usedNames) throws CoreException
	{
		for (IVMInstallType type : JavaRuntime.getVMInstallTypes())
		{
			if (!type.validateInstallLocation(home).isOK())
				continue;
			String base = "Maven Goals (" + folderName(home) + ")";
			String name = base;
			for (int i = 2; usedNames.contains(name); i++)
				name = base + " " + i;
			String id = String.valueOf(System.currentTimeMillis());
			while (type.findVMInstall(id) != null)
				id += "0";
			VMStandin standin = new VMStandin(type, id);
			standin.setName(name);
			standin.setInstallLocation(home);
			IVMInstall vm = standin.convertToRealVM();
			JavaRuntime.saveVMConfiguration();
			return vm;
		}
		throw new CoreException(new Status(
			IStatus.ERROR, MavenSettings.NODE, "JAVA_HOME in the Maven Goals preferences is not a JDK: " + home));
	}

	/** 목록에서 알아볼 수 있는 폴더 이름. macOS의 {@code temurin-21.jdk/Contents/Home}이면 temurin-21.jdk. */
	static String folderName(File home)
	{
		File contents = home.getParentFile();
		boolean bundle = home.getName().equals("Home") && contents != null && contents.getName().equals("Contents")
			&& contents.getParentFile() != null;
		// 이름이 컨테이너 경로의 한 마디가 되므로 구분자로 읽힐 글자는 쓰지 않는다.
		return (bundle ? contents.getParentFile() : home).getName().replaceAll("[/\\\\:]", "-");
	}
}
