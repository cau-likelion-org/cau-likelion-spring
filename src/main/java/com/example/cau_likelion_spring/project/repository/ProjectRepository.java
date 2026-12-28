package com.example.cau_likelion_spring.project.repository;

import com.example.cau_likelion_spring.project.domain.Project;
import com.example.cau_likelion_spring.project.domain.ProjectCategory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface ProjectRepository extends JpaRepository<Project, Long> {

    Page<Project> findByGeneration_IdAndCategory(Long generationId, ProjectCategory category, Pageable pageable);

    Page<Project> findByGeneration_Id(Long generationId, Pageable pageable);

    Page<Project> findByCategory(ProjectCategory category, Pageable pageable);

    /** 랜딩페이지에 노출된 프로젝트 (생성일 최신순). 응답에 기수 번호가 들어가서 기수를 함께 조회한다 */
    @Query("SELECT p FROM Project p JOIN FETCH p.generation WHERE p.isExposed = true ORDER BY p.createdAt DESC, p.id DESC")
    List<Project> findAllExposed();
}
