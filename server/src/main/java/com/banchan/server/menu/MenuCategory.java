package com.banchan.server.menu;

import lombok.Getter;

/** 선언 순서가 화면 표시 순서다. */
@Getter
public enum MenuCategory {

    TODAY_SPECIAL("오늘의 메뉴"),
    SOUP("국·찌개"),
    MAIN("요리"),
    FISH("생선 조림·구이"),
    NAMUL("나물"),
    STIR_FRIED("볶음·조림"),
    DRIED("마른반찬"),
    PICKLED("젓갈·절임"),
    FRIED("튀김");

    private final String label;

    MenuCategory(String label) {
        this.label = label;
    }
}
