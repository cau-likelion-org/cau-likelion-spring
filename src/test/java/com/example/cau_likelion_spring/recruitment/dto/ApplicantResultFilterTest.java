package com.example.cau_likelion_spring.recruitment.dto;

import com.example.cau_likelion_spring.recruitment.domain.ApplicationResult;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static com.example.cau_likelion_spring.recruitment.domain.ApplicationResult.FAIL;
import static com.example.cau_likelion_spring.recruitment.domain.ApplicationResult.HOLD;
import static com.example.cau_likelion_spring.recruitment.domain.ApplicationResult.PASS;
import static com.example.cau_likelion_spring.recruitment.dto.ApplicantResultFilter.DOCUMENT_FAIL;
import static com.example.cau_likelion_spring.recruitment.dto.ApplicantResultFilter.DOCUMENT_PASS;
import static com.example.cau_likelion_spring.recruitment.dto.ApplicantResultFilter.FINAL_FAIL;
import static com.example.cau_likelion_spring.recruitment.dto.ApplicantResultFilter.FINAL_PASS;
import static org.assertj.core.api.Assertions.assertThat;

class ApplicantResultFilterTest {

    @Test
    void 서류_탈락() {
        assertThat(matching(FAIL, null)).containsExactly(DOCUMENT_FAIL);
    }

    @Test
    void 서류만_합격하고_최종_결과가_없으면_서류_합격만() {
        assertThat(matching(PASS, null)).containsExactly(DOCUMENT_PASS);
    }

    @Test
    void 최종_합격자는_서류_합격에도_포함된다() {
        assertThat(matching(PASS, PASS)).containsExactlyInAnyOrder(DOCUMENT_PASS, FINAL_PASS);
    }

    @Test
    void 최종_탈락자는_서류_합격에도_포함된다() {
        assertThat(matching(PASS, FAIL)).containsExactlyInAnyOrder(DOCUMENT_PASS, FINAL_FAIL);
    }

    @Test
    void 서류_합격_후_면접_보류면_서류_합격만() {
        assertThat(matching(PASS, HOLD)).containsExactly(DOCUMENT_PASS);
    }

    @Test
    void 서류_보류나_미입력은_어디에도_해당하지_않는다() {
        assertThat(matching(HOLD, null)).isEmpty();
        assertThat(matching(null, null)).isEmpty();
    }

    private static List<ApplicantResultFilter> matching(ApplicationResult documentResult, ApplicationResult finalResult) {
        return Arrays.stream(ApplicantResultFilter.values())
                .filter(filter -> filter.matches(documentResult, finalResult))
                .toList();
    }
}
