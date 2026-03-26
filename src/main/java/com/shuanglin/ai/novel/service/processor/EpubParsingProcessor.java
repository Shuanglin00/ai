package com.shuanglin.ai.novel.service.processor;

import com.shuanglin.ai.utils.FileReadUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.FileNotFoundException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Set;

/**
 * EPUB 解析处理器
 * <p>
 * 负责解析 EPUB 文件，提取章节内容
 * </p>
 */
@Slf4j
@Component
public class EpubParsingProcessor implements KnowledgeProcessor {

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(".epub");
    private static final long MAX_FILE_SIZE = 100 * 1024 * 1024;

    @Override
    public String getName() {
        return "epubParsing";
    }

    @Override
    public ProcessingResult process(ProcessingContext context) {
        long startTime = System.currentTimeMillis();

        try {
            String epubPath = context.getAttribute("epubPath", null);
            if (epubPath == null) {
                return ProcessingResult.failure("epubPath 未设置");
            }

            // 验证文件路径
            File validatedFile = validateEpubPath(epubPath);

            // 解析 EPUB
            List<FileReadUtil.ParseResult> chapters = FileReadUtil.readEpubFile(validatedFile);

            context.setAttribute("chapters", chapters);
            context.setAttribute("totalChapters", chapters.size());

            long duration = System.currentTimeMillis() - startTime;

            ProcessingResult result = ProcessingResult.success(chapters);
            result.setDurationMs(duration);
            return result;

        } catch (Exception e) {
            log.error("EPUB 解析失败：{}", e.getMessage());
            return ProcessingResult.failure(e.getMessage());
        }
    }

    /**
     * 验证 EPUB 文件路径安全
     */
    private File validateEpubPath(String epubPath) throws FileNotFoundException {
        if (epubPath == null || epubPath.trim().isEmpty()) {
            throw new IllegalArgumentException("EPUB 路径不能为空");
        }

        Path path = Paths.get(epubPath).normalize();
        File file = path.toFile();

        if (!file.exists()) {
            throw new FileNotFoundException("文件不存在：" + epubPath);
        }

        if (!file.isFile()) {
            throw new IllegalArgumentException("路径不是文件：" + epubPath);
        }

        String fileName = file.getName().toLowerCase();
        boolean hasValidExtension = ALLOWED_EXTENSIONS.stream()
                .anyMatch(fileName::endsWith);
        if (!hasValidExtension) {
            throw new IllegalArgumentException("只允许 EPUB 文件，当前文件：" + fileName);
        }

        if (file.length() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException(
                    String.format("文件大小超过限制 (%dMB): %s", MAX_FILE_SIZE / (1024 * 1024), epubPath));
        }

        String normalizedPath = path.toString();
        if (normalizedPath.contains("..") || normalizedPath.contains("~")) {
            throw new SecurityException("非法文件路径，包含危险字符：" + epubPath);
        }

        log.debug("路径验证通过：{}", normalizedPath);
        return file;
    }
}
