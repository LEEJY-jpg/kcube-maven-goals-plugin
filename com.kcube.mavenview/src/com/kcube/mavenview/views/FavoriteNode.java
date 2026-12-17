package com.kcube.mavenview.views;

/**
 * 트리 맨 위에 고정되는 즐겨찾기 항목 하나. 같은 항목 문자열이면 같은 노드로 취급하므로 트리를 갱신해도 선택이 유지된다.
 *
 * @param entry 즐겨찾기 항목 문자열("pom경로\tgoal")
 */
record FavoriteNode(String entry)
{
	/**
	 * 즐겨찾기 폴더 안에서 같은 프로젝트(pom)의 항목을 묶는 그룹 노드.
	 *
	 * @param pom 프로젝트 pom 경로(항목 문자열의 pom 부분)
	 */
	record Group(String pom)
	{
	}

	/** 즐겨찾기 항목들을 담는 최상위 폴더 노드. */
	enum Folder
	{
		INSTANCE
	}
}
