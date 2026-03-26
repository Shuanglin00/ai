package com.shuanglin.ai.rag.document.reader;

import com.shuanglin.ai.rag.document.model.EpubChapter;
import com.shuanglin.ai.utils.FileReadUtil;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * EPUB文档读取器
 * <p>
 * 支持EPUB格式文档的读取和章节解析
 * </p>
 *
 * @author Shuanglin
 * @since 1.0.0
 */
@Slf4j
public class EpubReader implements DocumentReader {

    private static final long MAX_FILE_SIZE = 100 * 1024 * 1024; // 100MB

    @Override
    public boolean supports(File file) {
        return file != null && file.getName().toLowerCase().endsWith(".epub");
    }

    @Override
    public String read(File file) throws IOException {
        // 文件大小检查
        if (file.length() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("EPUB文件超过大小限制: " + MAX_FILE_SIZE);
        }

        List<FileReadUtil.ParseResult> chapters = FileReadUtil.readEpubFile(file);
        if (chapters == null || chapters.isEmpty()) {
            log.warn("EPUB文件解析结果为空: {}", file.getName());
            return "";
        }

        return chapters.stream()
                .filter(Objects::nonNull)
                .map(FileReadUtil.ParseResult::getContent)
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.joining("\n\n"));
    }

    @Override
    public String[] getSupportedExtensions() {
        return new String[]{".epub"};
    }

    /**
     * 获取章节读取器
     *
     * @param file EPUB文件
     * @param maxChapters 最大章节数
     * @return 章节读取器
     * @throws IOException 读取异常
     */
    public EpubChapterReader getChapterReader(File file, int maxChapters) throws IOException {
        return new EpubChapterReader(file, maxChapters);
    }
}
