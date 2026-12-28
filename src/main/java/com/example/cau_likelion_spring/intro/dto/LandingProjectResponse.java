package com.example.cau_likelion_spring.intro.dto;

import com.example.cau_likelion_spring.project.domain.Project;
import com.example.cau_likelion_spring.project.domain.ProjectCategory;
import io.swagger.v3.oas.annotations.media.Schema;

/** 홈 캐러셀용 노출 프로젝트. 프로젝트 목록 응답에서 캐러셀에 쓰는 필드만 담는다. */
public record LandingProjectResponse(

        @Schema(description = "프로젝트 ID", example = "1")
        Long id,

        @Schema(description = "기수 번호", example = "13")
        Integer generationNumber,

        @Schema(description = "프로젝트 제목")
        String title,

        @Schema(description = "프로젝트 카테고리")
        ProjectCategory category,

        @Schema(description = "프로젝트 하이라이트 텍스트 배너 (이미지가 아닌 문구, 없으면 null)", example = "2026 멋대 최우수 출품작")
        String banner,

        @Schema(description = "대표 이미지 URL (대표 이미지가 없으면 null)")
        String thumbnailUrl
) {

    public static LandingProjectResponse of(Project project, String thumbnailUrl) {
        return new LandingProjectResponse(project.getId(), project.getGeneration().getNumber(), project.getTitle(),
                project.getCategory(), project.getBanner(), thumbnailUrl);
    }
}
