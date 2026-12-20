package com.example.cau_likelion_spring.project.service;

import com.example.cau_likelion_spring.organization.domain.Generation;
import com.example.cau_likelion_spring.global.dto.PageResponse;
import com.example.cau_likelion_spring.global.exception.CustomException;
import com.example.cau_likelion_spring.global.exception.ErrorCode;
import com.example.cau_likelion_spring.organization.repository.GenerationRepository;
import com.example.cau_likelion_spring.project.domain.Project;
import com.example.cau_likelion_spring.project.domain.ProjectCategory;
import com.example.cau_likelion_spring.project.domain.ProjectImage;
import com.example.cau_likelion_spring.project.domain.ProjectLink;
import com.example.cau_likelion_spring.project.domain.ProjectMember;
import com.example.cau_likelion_spring.project.dto.ProjectRequest;
import com.example.cau_likelion_spring.project.dto.ProjectResponse;
import com.example.cau_likelion_spring.project.repository.ProjectImageRepository;
import com.example.cau_likelion_spring.project.repository.ProjectLinkRepository;
import com.example.cau_likelion_spring.project.repository.ProjectMemberRepository;
import com.example.cau_likelion_spring.project.repository.ProjectRepository;
import com.example.cau_likelion_spring.global.util.S3Uploader;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final ProjectImageRepository projectImageRepository;
    private final ProjectLinkRepository projectLinkRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final GenerationRepository generationRepository;
    private final S3Uploader s3Uploader;

    @Transactional
    public ProjectResponse create(ProjectRequest request) {
        Generation generation = getGeneration(request.generationId());

        Project project = projectRepository.save(Project.builder()
                .generation(generation)
                .title(request.title())
                .category(request.category())
                .stack(request.stack())
                .tagline(request.tagline())
                .summary(request.summary())
                .teamName(request.teamName())
                .startDate(request.startDate())
                .endDate(request.endDate())
                .banner(request.banner())
                .build());

        saveChildren(project, request);

        return toResponse(project);
    }

    public PageResponse<ProjectResponse> getAll(Long generationId, ProjectCategory category, Pageable pageable) {
        // 1. 기수 내림차순 -> 2. 시작일 내림차순 -> 3. 이름(title) 오름차순
        Sort sort = Sort.by(
                Sort.Order.desc("generation.number"),
                Sort.Order.desc("startDate"),
                Sort.Order.asc("title")
        );
        Pageable sortedPageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort);

        Page<Project> projectPage;
        if (generationId != null && category != null) {
            projectPage = projectRepository.findByGeneration_IdAndCategory(generationId, category, sortedPageable);
        } else if (generationId != null) {
            projectPage = projectRepository.findByGeneration_Id(generationId, sortedPageable);
        } else if (category != null) {
            projectPage = projectRepository.findByCategory(category, sortedPageable);
        } else {
            projectPage = projectRepository.findAll(sortedPageable);
        }

        List<Project> projects = projectPage.getContent();
        if (projects.isEmpty()) {
            return PageResponse.from(new PageImpl<ProjectResponse>(List.of(), sortedPageable, projectPage.getTotalElements()));
        }

        // 이 페이지의 이미지·링크·멤버를 한 번씩 조회해서 프로젝트 id별로 묶음 (프로젝트마다 조회하는 N+1 방지)
        Map<Long, List<ProjectImage>> imagesByProjectId = projectImageRepository.findAllByProjectIn(projects).stream()
                .collect(Collectors.groupingBy(image -> image.getProject().getId()));
        Map<Long, List<ProjectLink>> linksByProjectId = projectLinkRepository.findAllByProjectIn(projects).stream()
                .collect(Collectors.groupingBy(link -> link.getProject().getId()));
        Map<Long, List<ProjectMember>> membersByProjectId = projectMemberRepository.findAllByProjectIn(projects).stream()
                .collect(Collectors.groupingBy(member -> member.getProject().getId()));

        return PageResponse.from(projectPage, project -> ProjectResponse.of(project,
                imagesByProjectId.getOrDefault(project.getId(), List.of()),
                linksByProjectId.getOrDefault(project.getId(), List.of()),
                membersByProjectId.getOrDefault(project.getId(), List.of())));
    }

    public ProjectResponse getById(Long id) {
        return toResponse(getProject(id));
    }

    @Transactional
    public ProjectResponse update(Long id, ProjectRequest request) {
        Project project = getProject(id);
        Generation generation = getGeneration(request.generationId());

        project.update(generation, request.title(), request.category(), request.stack(), request.tagline(),
                request.summary(), request.teamName(), request.startDate(), request.endDate(), request.banner());

        // 새 목록에 없는(=제거된) 이미지의 S3 파일만 삭제 - 그대로 유지되는 이미지의 URL을 지우면 안 되므로 차집합만 계산
        Set<String> newImageUrls = nullToEmpty(request.images()).stream()
                .map(ProjectRequest.ImageRequest::imageUrl)
                .collect(Collectors.toSet());
        projectImageRepository.findAllByProject(project).stream()
                .map(ProjectImage::getImageUrl)
                .filter(url -> !newImageUrls.contains(url))
                .forEach(s3Uploader::deleteByUrl);
        projectImageRepository.deleteAllByProject(project);
        projectLinkRepository.deleteAllByProject(project);
        projectMemberRepository.deleteAllByProject(project);

        saveChildren(project, request);

        return toResponse(project);
    }

    @Transactional
    public void delete(Long id) {
        Project project = getProject(id);

        projectImageRepository.findAllByProject(project).forEach(image -> s3Uploader.deleteByUrl(image.getImageUrl()));
        projectImageRepository.deleteAllByProject(project);
        projectLinkRepository.deleteAllByProject(project);
        projectMemberRepository.deleteAllByProject(project);

        projectRepository.delete(project);
    }

    private void saveChildren(Project project, ProjectRequest request) {
        List<ProjectImage> images = nullToEmpty(request.images()).stream()
                .map(image -> ProjectImage.builder()
                        .project(project)
                        .imageUrl(image.imageUrl())
                        .isMain(image.isMain())
                        .displayOrder(image.displayOrder())
                        .build())
                .toList();
        projectImageRepository.saveAll(images);

        List<ProjectLink> links = nullToEmpty(request.links()).stream()
                .map(link -> ProjectLink.builder()
                        .project(project)
                        .platform(link.platform())
                        .url(link.url())
                        .build())
                .toList();
        projectLinkRepository.saveAll(links);

        List<ProjectMember> members = nullToEmpty(request.members()).stream()
                .map(member -> ProjectMember.builder()
                        .project(project)
                        .name(member.name())
                        .part(member.part())
                        .build())
                .toList();
        projectMemberRepository.saveAll(members);
    }

    private ProjectResponse toResponse(Project project) {
        List<ProjectImage> images = projectImageRepository.findAllByProject(project);
        List<ProjectLink> links = projectLinkRepository.findAllByProject(project);
        List<ProjectMember> members = projectMemberRepository.findAllByProject(project);
        return ProjectResponse.of(project, images, links, members);
    }

    private Project getProject(Long id) {
        return projectRepository.findById(id)
                .orElseThrow(() -> new CustomException(ErrorCode.PROJECT_NOT_FOUND, "존재하지 않는 프로젝트입니다. id=" + id));
    }

    private Generation getGeneration(Long id) {
        return generationRepository.findById(id)
                .orElseThrow(() -> new CustomException(ErrorCode.GENERATION_NOT_FOUND, "존재하지 않는 기수입니다. id=" + id));
    }

    private static <T> List<T> nullToEmpty(List<T> list) {
        return list == null ? Collections.emptyList() : list;
    }
}
