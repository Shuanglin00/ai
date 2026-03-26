package com.shuanglin.ai.rag.document.model;

import com.shuanglin.ai.rag.document.DocumentScanService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.StringUtils;

/**
 * EPUB章节数据类
 * <p>
 * 实现Chapter接口，用于统一章节数据处理
 * </p>
 *
 * @author Shuanglin
 * @since 1.0.0
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EpubChapter implements DocumentScanService.Chapter {
    private String title;
    private String content;
    private int chapterIndex;
    private String sourceFile;

    @Override
    public String getTitle() {
        return title;
    }

    @Override
    public String getContent() {
        return content;
    }

    @Override
    public int getChapterIndex() {
        return chapterIndex;
    }

    @Override
    public String getSourceFile() {
        return sourceFile;
    }

    @Override
    public String getDisplayName() {
        return StringUtils.isNotBlank(title) ? title : "第" + chapterIndex + "章";
    }

    @Override
    public int getWordCount() {
        return StringUtils.length(content);
    }
}
