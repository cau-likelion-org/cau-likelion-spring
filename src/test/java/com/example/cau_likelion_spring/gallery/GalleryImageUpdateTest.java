package com.example.cau_likelion_spring.gallery;

import com.example.cau_likelion_spring.gallery.history.domain.History;
import com.example.cau_likelion_spring.gallery.history.domain.HistoryImage;
import com.example.cau_likelion_spring.gallery.history.dto.HistoryUpdateRequest;
import com.example.cau_likelion_spring.gallery.history.repository.HistoryImageRepository;
import com.example.cau_likelion_spring.gallery.history.repository.HistoryRepository;
import com.example.cau_likelion_spring.gallery.history.service.HistoryService;
import com.example.cau_likelion_spring.gallery.project.domain.ProjectGallery;
import com.example.cau_likelion_spring.gallery.project.domain.ProjectGalleryImage;
import com.example.cau_likelion_spring.gallery.project.dto.ProjectGalleryUpdateRequest;
import com.example.cau_likelion_spring.gallery.project.repository.ProjectGalleryImageRepository;
import com.example.cau_likelion_spring.gallery.project.repository.ProjectGalleryRepository;
import com.example.cau_likelion_spring.gallery.project.service.ProjectGalleryService;
import com.example.cau_likelion_spring.gallery.session.domain.Session;
import com.example.cau_likelion_spring.gallery.session.domain.SessionImage;
import com.example.cau_likelion_spring.gallery.session.dto.SessionUpdateRequestDto;
import com.example.cau_likelion_spring.gallery.session.repository.SessionImageRepository;
import com.example.cau_likelion_spring.gallery.session.repository.SessionRepository;
import com.example.cau_likelion_spring.gallery.session.service.SessionService;
import com.example.cau_likelion_spring.global.util.S3Uploader;
import com.example.cau_likelion_spring.organization.domain.Generation;
import com.example.cau_likelion_spring.organization.domain.GenerationStatus;
import com.example.cau_likelion_spring.organization.domain.Part;
import com.example.cau_likelion_spring.organization.repository.GenerationRepository;
import com.example.cau_likelion_spring.organization.repository.PartRepository;
import com.example.cau_likelion_spring.project.domain.ProjectCategory;
import io.awspring.cloud.s3.S3Template;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * 세션·추억·프로젝트 갤러리 수정 시 S3에서 지워지는 파일을 확인한다.
 * 기존 게시물은 본문 이미지가 A, B, C이고 그중 A가 썸네일이다.
 */
class GalleryImageUpdateTest {

    private static final String A = "https://bucket.s3.amazonaws.com/a.png";
    private static final String B = "https://bucket.s3.amazonaws.com/b.png";
    private static final String C = "https://bucket.s3.amazonaws.com/c.png";
    private static final String D = "https://bucket.s3.amazonaws.com/d.png";
    private static final LocalDate DATE = LocalDate.of(2026, 12, 20);

    enum Gallery { SESSION, HISTORY, PROJECT }

    @ParameterizedTest
    @EnumSource(Gallery.class)
    void 본문에_남아_있는_사진으로_썸네일을_바꾸면_아무_파일도_지우지_않는다(Gallery gallery) {
        assertThat(deletedKeys(gallery, B, List.of(A, B, C))).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(Gallery.class)
    void 이미지_목록을_생략하고_썸네일만_바꿔도_본문_사진을_지우지_않는다(Gallery gallery) {
        assertThat(deletedKeys(gallery, B, null)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(Gallery.class)
    void 썸네일로_쓰는_사진을_본문에서만_빼면_지우지_않는다(Gallery gallery) {
        assertThat(deletedKeys(gallery, null, List.of(B, C))).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(Gallery.class)
    void 썸네일과_본문_어디에도_없는_사진만_한_번씩_지운다(Gallery gallery) {
        assertThat(deletedKeys(gallery, D, List.of(B, D))).containsExactlyInAnyOrder("a.png", "c.png");
    }

    /** 게시물을 수정하고, S3에서 삭제된 파일의 키를 돌려준다 */
    private List<String> deletedKeys(Gallery gallery, String thumbnailUrl, List<String> imageUrls) {
        S3Template s3Template = mock(S3Template.class);
        S3Uploader s3Uploader = new S3Uploader(s3Template);
        ReflectionTestUtils.setField(s3Uploader, "bucket", "bucket");

        switch (gallery) {
            case SESSION -> updateSession(s3Uploader, thumbnailUrl, imageUrls);
            case HISTORY -> updateHistory(s3Uploader, thumbnailUrl, imageUrls);
            case PROJECT -> updateProjectGallery(s3Uploader, thumbnailUrl, imageUrls);
        }

        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(s3Template, atLeast(0)).deleteObject(eq("bucket"), keys.capture());
        return keys.getAllValues();
    }

    private void updateSession(S3Uploader s3Uploader, String thumbnailUrl, List<String> imageUrls) {
        SessionRepository sessions = mock(SessionRepository.class);
        SessionImageRepository images = mock(SessionImageRepository.class);
        Session session = Session.builder().part(new Part(generation(), "백엔드")).title("제목").thumbnailUrl(A).build();
        given(sessions.findById(1L)).willReturn(Optional.of(session));
        given(images.findAllBySession(session)).willReturn(List.of(
                new SessionImage(session, A), new SessionImage(session, B), new SessionImage(session, C)));
        SessionUpdateRequestDto request = new SessionUpdateRequestDto();
        ReflectionTestUtils.setField(request, "thumbnailUrl", thumbnailUrl);
        ReflectionTestUtils.setField(request, "imageUrls", imageUrls);

        new SessionService(sessions, images, mock(PartRepository.class), s3Uploader).updateSession(1L, request);
    }

    private void updateHistory(S3Uploader s3Uploader, String thumbnailUrl, List<String> imageUrls) {
        HistoryRepository histories = mock(HistoryRepository.class);
        HistoryImageRepository images = mock(HistoryImageRepository.class);
        History history = History.builder().generation(generation()).title("제목").thumbnailUrl(A).startDate(DATE).build();
        given(histories.findById(1L)).willReturn(Optional.of(history));
        given(images.findByHistoryOrderByIdAsc(history)).willReturn(List.of(
                new HistoryImage(history, A), new HistoryImage(history, B), new HistoryImage(history, C)));

        new HistoryService(histories, images, generationRepository(), s3Uploader)
                .update(1L, new HistoryUpdateRequest(1L, "제목", null, DATE, null, thumbnailUrl, imageUrls));
    }

    private void updateProjectGallery(S3Uploader s3Uploader, String thumbnailUrl, List<String> imageUrls) {
        ProjectGalleryRepository galleries = mock(ProjectGalleryRepository.class);
        ProjectGalleryImageRepository images = mock(ProjectGalleryImageRepository.class);
        ProjectGallery gallery = ProjectGallery.builder().generation(generation()).category(ProjectCategory.ETC)
                .title("제목").thumbnailUrl(A).startDate(DATE).build();
        given(galleries.findById(1L)).willReturn(Optional.of(gallery));
        given(images.findByProjectGalleryOrderByIdAsc(gallery)).willReturn(List.of(
                new ProjectGalleryImage(gallery, A), new ProjectGalleryImage(gallery, B), new ProjectGalleryImage(gallery, C)));

        new ProjectGalleryService(galleries, images, generationRepository(), s3Uploader).update(1L,
                new ProjectGalleryUpdateRequest(1L, ProjectCategory.ETC, "제목", null, DATE, null, thumbnailUrl, imageUrls));
    }

    private static GenerationRepository generationRepository() {
        GenerationRepository generations = mock(GenerationRepository.class);
        given(generations.findById(any())).willReturn(Optional.of(generation()));
        return generations;
    }

    private static Generation generation() {
        return new Generation(14, GenerationStatus.IN_ACTIVITY, 2026);
    }
}
