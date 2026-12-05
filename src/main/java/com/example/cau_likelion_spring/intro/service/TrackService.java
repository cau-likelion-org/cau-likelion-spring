package com.example.cau_likelion_spring.intro.service;

import com.example.cau_likelion_spring.intro.domain.Track;
import com.example.cau_likelion_spring.intro.dto.TrackRequestDto;
import com.example.cau_likelion_spring.intro.dto.TrackResponseDto;
import com.example.cau_likelion_spring.intro.repository.CurriculumRepository;
import com.example.cau_likelion_spring.intro.repository.TrackRepository;
import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TrackService {

    private final TrackRepository trackRepository;
    private final CurriculumRepository curriculumRepository;

    @Transactional
    public TrackResponseDto createTrack(TrackRequestDto request) {
        Track track = Track.builder()
                .koName(request.getKoName())
                .enName(request.getEnName())
                .introduction(request.getIntroduction())
                .techStack(request.getTechStack())
                .build();

        return TrackResponseDto.from(trackRepository.save(track));
    }

    public List<TrackResponseDto> getTrackList() {
        return trackRepository.findAll().stream()
                .map(TrackResponseDto::from)
                .toList();
    }

    @Transactional
    public TrackResponseDto updateTrack(Long id, TrackRequestDto request) {
        Track track = findTrackById(id);
        track.update(request.getKoName(), request.getEnName(), request.getIntroduction(), request.getTechStack());
        return TrackResponseDto.from(track);
    }

    /**
     * 트랙을 삭제한다. 커리큘럼이 트랙을 외래키로 가리키므로, 그 트랙의 커리큘럼을 먼저 지운 뒤 트랙을 지운다
     * (같은 트랜잭션이라 중간에 실패하면 둘 다 취소된다).
     */
    @Transactional
    public void deleteTrack(Long id) {
        Track track = findTrackById(id);
        curriculumRepository.deleteAllByTrack(track);
        trackRepository.delete(track);
    }

    private Track findTrackById(Long id) {
        return trackRepository.findById(id)
                .orElseThrow(() -> new CustomException(ErrorCode.TRACK_NOT_FOUND, "존재하지 않는 트랙입니다. id=" + id));
    }
}
