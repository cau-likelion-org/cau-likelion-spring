package com.example.cau_likelion_spring.project.repository;

import com.example.cau_likelion_spring.project.domain.Project;
import com.example.cau_likelion_spring.project.domain.ProjectImage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProjectImageRepository extends JpaRepository<ProjectImage, Long> {

    List<ProjectImage> findAllByProject(Project project);

    List<ProjectImage> findAllByProjectIn(List<Project> projects);

    List<ProjectImage> findAllByProjectInAndIsMainTrue(List<Project> projects);

    void deleteAllByProject(Project project);
}
