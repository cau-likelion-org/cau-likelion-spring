package com.example.cau_likelion_spring.intro.domain;

/**
 * 활동 카드의 버튼 클릭 시 이동할 페이지 (선택 사항)
 */
public enum PageNavigation {
    INTRO_CURRICULUM,   // 소개 페이지 - 커리큘럼 영역
    PROJECT,            // 프로젝트 페이지
    GALLERY_SESSION,    // 갤러리 - 세션 페이지
    GALLERY_PROJECT,    // 갤러리 - 프로젝트 페이지
    GALLERY_HISTORY     // 갤러리 - 추억 페이지 (추억 탭은 history로 통일: /api/gallery/histories)
}
