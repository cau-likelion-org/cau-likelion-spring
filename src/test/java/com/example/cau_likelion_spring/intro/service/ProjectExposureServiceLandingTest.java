package com.example.cau_likelion_spring.intro.service;

import com.example.cau_likelion_spring.global.config.JpaAuditingConfig;
import com.example.cau_likelion_spring.intro.dto.LandingProjectResponse;
import com.example.cau_likelion_spring.organization.domain.Generation;
import com.example.cau_likelion_spring.organization.domain.GenerationStatus;
import com.example.cau_likelion_spring.organization.repository.GenerationRepository;
import com.example.cau_likelion_spring.project.domain.Project;
import com.example.cau_likelion_spring.project.domain.ProjectCategory;
import com.example.cau_likelion_spring.project.domain.ProjectImage;
import com.example.cau_likelion_spring.project.repository.ProjectImageRepository;
import com.example.cau_likelion_spring.project.repository.ProjectRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 홈 캐러셀용 노출 프로젝트 조회가 노출된 것만 생성일 최신순으로, 대표 이미지와 함께 주는지 확인 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({ProjectExposureService.class, JpaAuditingConfig.class})
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        // Generation.year가 H2 표준 모드에선 예약어라서 테스트 DB에서만 YEAR를 비예약어로 취급
        "spring.datasource.url=jdbc:h2:mem:landing-project-test;DB_CLOSE_DELAY=-1;NON_KEYWORDS=YEAR",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true"
})
class ProjectExposureServiceLandingTest {

    @Autowired
    private ProjectExposureService projectExposureService;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private ProjectImageRepository projectImageRepository;

    @Autowired
    private GenerationRepository generationRepository;

    @Test
    void 노출된_프로젝트만_생성일_최신순으로_캐러셀_필드와_대표_이미지를_준다() {
        Generation generation = generationRepository.save(
                Generation.builder().number(13).year(2025).status(GenerationStatus.AFTER_ACTIVITY).build());
        Project older = save(generation, "먼저 만든 프로젝트", "최우수상");
        Project hidden = save(generation, "노출 안 된 프로젝트", null);
        Project newer = save(generation, "나중에 만든 프로젝트", null);
        image(older, "https://s3/older-sub.jpg", false, 1);
        image(older, "https://s3/older-main.jpg", true, 0);
        image(hidden, "https://s3/hidden-main.jpg", true, 0);
        image(newer, "https://s3/newer-sub.jpg", false, 0); // 대표 이미지 없음

        projectExposureService.updateExposure(List.of(older.getId(), newer.getId()));

        List<LandingProjectResponse> response = projectExposureService.getExposedProjects();

        assertThat(response).extracting(LandingProjectResponse::title).containsExactly("나중에 만든 프로젝트", "먼저 만든 프로젝트");

        LandingProjectResponse newerResponse = response.get(0);
        assertThat(newerResponse.thumbnailUrl()).isNull();
        assertThat(newerResponse.banner()).isNull();

        LandingProjectResponse olderResponse = response.get(1);
        assertThat(olderResponse.id()).isEqualTo(older.getId());
        assertThat(olderResponse.generationNumber()).isEqualTo(13);
        assertThat(olderResponse.category()).isEqualTo(ProjectCategory.HACKATHON);
        assertThat(olderResponse.banner()).isEqualTo("최우수상");
        assertThat(olderResponse.thumbnailUrl()).isEqualTo("https://s3/older-main.jpg");
    }

    @Test
    void 노출된_프로젝트가_없으면_빈_목록이다() {
        assertThat(projectExposureService.getExposedProjects()).isEmpty();
    }

    private Project save(Generation generation, String title, String banner) {
        return projectRepository.save(Project.builder()
                .generation(generation).title(title).category(ProjectCategory.HACKATHON).banner(banner).build());
    }

    private void image(Project project, String url, boolean isMain, int displayOrder) {
        projectImageRepository.save(ProjectImage.builder()
                .project(project).imageUrl(url).isMain(isMain).displayOrder(displayOrder).build());
    }
}
