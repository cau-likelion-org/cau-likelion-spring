package com.example.cau_likelion_spring.gallery.history.service;

import com.example.cau_likelion_spring.gallery.history.domain.History;
import com.example.cau_likelion_spring.gallery.history.domain.HistoryImage;
import com.example.cau_likelion_spring.gallery.history.dto.HistoryCreateRequest;
import com.example.cau_likelion_spring.gallery.history.dto.HistoryDetailResponse;
import com.example.cau_likelion_spring.gallery.history.dto.HistoryListResponse;
import com.example.cau_likelion_spring.gallery.history.dto.HistoryUpdateRequest;
import com.example.cau_likelion_spring.gallery.history.repository.HistoryImageRepository;
import com.example.cau_likelion_spring.gallery.history.repository.HistoryRepository;
import com.example.cau_likelion_spring.global.dto.PageResponse;
import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.global.util.S3Uploader;
import com.example.cau_likelion_spring.organization.domain.Generation;
import com.example.cau_likelion_spring.organization.repository.GenerationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HistoryService {

    private final HistoryRepository historyRepository;
    private final HistoryImageRepository historyImageRepository;
    private final GenerationRepository generationRepository;
    private final S3Uploader s3Uploader;

    public PageResponse<HistoryListResponse> getList(Integer generationNumber, Pageable pageable) {
        Page<History> histories = (generationNumber != null)
                ? historyRepository.findByGeneration_NumberOrderByStartDateDescTitleAsc(generationNumber, pageable)
                : historyRepository.findAllByOrderByGeneration_NumberDescStartDateDescTitleAsc(pageable);
        return PageResponse.from(histories, HistoryListResponse::from);
    }

    public HistoryDetailResponse getDetail(Long id) {
        History history = getHistory(id);
        List<String> imageUrls = getImageUrls(history);
        return HistoryDetailResponse.of(history, imageUrls);
    }

    @Transactional
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN', 'PRESIDENT')")
    public HistoryDetailResponse create(HistoryCreateRequest request) {
        Generation generation = getGeneration(request.generationId());

        History history = historyRepository.save(History.builder()
                .generation(generation)
                .title(request.title())
                .thumbnailUrl(request.thumbnailUrl())
                .description(request.description())
                .startDate(request.startDate())
                .endDate(request.endDate())
                .build());

        saveImages(history, request.imageUrls());

        return HistoryDetailResponse.of(history, request.imageUrls());
    }

    @Transactional
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN', 'PRESIDENT')")
    public HistoryDetailResponse update(Long id, HistoryUpdateRequest request) {
        History history = getHistory(id);
        Generation generation = getGeneration(request.generationId());

        history.update(generation, request.title(), request.description(), request.startDate(), request.endDate());

        String oldThumbnailUrl = history.getThumbnailUrl();
        List<String> oldImageUrls = getImageUrls(history);

        if (request.thumbnailUrl() != null) {
            history.updateThumbnail(request.thumbnailUrl());
        }

        List<String> imageUrls;
        if (request.imageUrls() != null && !request.imageUrls().isEmpty()) {
            historyImageRepository.deleteAllByHistory(history);
            imageUrls = request.imageUrls();
            saveImages(history, imageUrls);
        } else {
            imageUrls = oldImageUrls;
        }

        s3Uploader.deleteUnused(oldThumbnailUrl, oldImageUrls, history.getThumbnailUrl(), imageUrls);

        return HistoryDetailResponse.of(history, imageUrls);
    }

    @Transactional
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN', 'PRESIDENT')")
    public void delete(Long id) {
        History history = getHistory(id);
        s3Uploader.deleteByUrl(history.getThumbnailUrl());
        getImageUrls(history).forEach(s3Uploader::deleteByUrl);
        historyImageRepository.deleteAllByHistory(history);
        historyRepository.delete(history);
    }

    private void saveImages(History history, List<String> imageUrls) {
        for (String imageUrl : imageUrls) {
            historyImageRepository.save(HistoryImage.builder()
                    .history(history)
                    .imageUrl(imageUrl)
                    .build());
        }
    }

    private List<String> getImageUrls(History history) {
        return historyImageRepository.findByHistoryOrderByIdAsc(history).stream()
                .map(HistoryImage::getImageUrl)
                .toList();
    }

    private History getHistory(Long id) {
        return historyRepository.findById(id)
                .orElseThrow(() -> new CustomException(ErrorCode.HISTORY_NOT_FOUND, "존재하지 않는 게시물입니다. id=" + id));
    }

    private Generation getGeneration(Long generationId) {
        return generationRepository.findById(generationId)
                .orElseThrow(() -> new CustomException(ErrorCode.GENERATION_NOT_FOUND, "존재하지 않는 기수입니다. id=" + generationId));
    }
}
