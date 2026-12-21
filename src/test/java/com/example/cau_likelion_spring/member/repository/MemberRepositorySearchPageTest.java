package com.example.cau_likelion_spring.member.repository;

import com.example.cau_likelion_spring.global.config.JpaAuditingConfig;
import com.example.cau_likelion_spring.member.domain.Member;
import com.example.cau_likelion_spring.member.domain.MemberRole;
import com.example.cau_likelion_spring.organization.domain.Generation;
import com.example.cau_likelion_spring.organization.domain.GenerationStatus;
import com.example.cau_likelion_spring.organization.domain.Part;
import com.example.cau_likelion_spring.organization.repository.GenerationRepository;
import com.example.cau_likelion_spring.organization.repository.PartRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.TestPropertySource;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 구성원 검색 쿼리가 필터를 적용한 개수로 전체 개수를 세고, id 순서대로 페이지를 나누는지 확인 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import(JpaAuditingConfig.class)
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        // Generation.year가 H2 표준 모드에선 예약어라서 테스트 DB에서만 YEAR를 비예약어로 취급
        "spring.datasource.url=jdbc:h2:mem:member-search-page-test;DB_CLOSE_DELAY=-1;NON_KEYWORDS=YEAR",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true"
})
class MemberRepositorySearchPageTest {

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private GenerationRepository generationRepository;

    @Autowired
    private PartRepository partRepository;

    private final List<Long> backendIds = new ArrayList<>();
    private Long backendPartId;

    @BeforeEach
    void setUp() {
        Generation generation = generationRepository.save(
                Generation.builder().number(14).year(2026).status(GenerationStatus.IN_ACTIVITY).build());
        Part backend = partRepository.save(Part.builder().generation(generation).name("백엔드").build());
        Part frontend = partRepository.save(Part.builder().generation(generation).name("프론트엔드").build());
        backendPartId = backend.getId();

        for (int i = 1; i <= 5; i++) {
            backendIds.add(memberRepository.save(Member.builder()
                    .name("백엔드" + i).email("backend" + i + "@test.com").role(MemberRole.BABY_LION).part(backend).build()).getId());
        }
        for (int i = 1; i <= 3; i++) {
            memberRepository.save(Member.builder()
                    .name("프론트" + i).email("frontend" + i + "@test.com").role(MemberRole.BABY_LION).part(frontend).build());
        }
        // 파트가 없는 구성원도 LEFT JOIN으로 전체 조회에 포함되어야 함
        memberRepository.save(Member.builder().name("파트없음").email("nopart@test.com").role(MemberRole.STAFF).build());
    }

    @Test
    void 필터한_결과로_전체_개수를_세고_id_순서로_페이지를_나눈다() {
        Page<Member> secondPage = memberRepository.search(null, null, backendPartId, null, PageRequest.of(1, 2));

        assertThat(secondPage.getTotalElements()).isEqualTo(5);
        assertThat(secondPage.getTotalPages()).isEqualTo(3);
        assertThat(secondPage.getContent()).extracting(Member::getId)
                .containsExactly(backendIds.get(2), backendIds.get(3));
    }

    @Test
    void 필터가_없으면_파트_없는_구성원까지_모두_센다() {
        Page<Member> firstPage = memberRepository.search(null, null, null, null, PageRequest.of(0, 4));

        assertThat(firstPage.getTotalElements()).isEqualTo(9);
        assertThat(firstPage.getContent()).hasSize(4);
        assertThat(firstPage.hasNext()).isTrue();
    }

    @Test
    void 마지막_페이지를_넘으면_빈_목록이고_전체_개수는_유지한다() {
        Page<Member> outOfRange = memberRepository.search("백엔드", null, null, null, PageRequest.of(10, 2));

        assertThat(outOfRange.getContent()).isEmpty();
        assertThat(outOfRange.getTotalElements()).isEqualTo(5);
    }
}
