-- 이미지 WebP 일괄 변환 ① 대상 목록 뽑기
-- 갤러리(세션·추억·프로젝트)와 프로젝트 이미지 URL 중 png/jpg/jpeg만, 중복 없이 한 줄에 하나씩 출력한다.
-- 썸네일이 이미지 목록과 같은 파일일 수 있어서 DISTINCT로 파일 단위 한 번만 뽑는다.
--
-- 실행 (EC2): mysql ... -N -B < 01-export-targets.sql > targets.csv
--   -N: 컬럼 이름 줄 없이, -B: 표 테두리 없이 값만 출력

SELECT DISTINCT url
FROM (
    SELECT thumbnail_url AS url FROM `session`
    UNION ALL SELECT image_url FROM session_image
    UNION ALL SELECT thumbnail_url FROM history
    UNION ALL SELECT image_url FROM history_image
    UNION ALL SELECT thumbnail_url FROM project_gallery
    UNION ALL SELECT image_url FROM project_gallery_image
    UNION ALL SELECT image_url FROM project_image
    UNION ALL SELECT banner FROM project
) AS all_urls
WHERE url IS NOT NULL
  AND (LOWER(url) LIKE '%.png' OR LOWER(url) LIKE '%.jpg' OR LOWER(url) LIKE '%.jpeg')
ORDER BY url;
