package com.example.cau_likelion_spring.project.repository;

import com.example.cau_likelion_spring.project.domain.Project;
import com.example.cau_likelion_spring.project.domain.ProjectCategory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProjectRepository extends JpaRepository<Project, Long> {

    Page<Project> findByGeneration_IdAndCategory(Long generationId, ProjectCategory category, Pageable pageable);

    Page<Project> findByGeneration_Id(Long generationId, Pageable pageable);

    Page<Project> findByCategory(ProjectCategory category, Pageable pageable);
}
