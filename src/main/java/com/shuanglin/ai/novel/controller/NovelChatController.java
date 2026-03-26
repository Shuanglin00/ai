package com.shuanglin.ai.novel.controller;

import com.shuanglin.ai.novel.service.NovelScanService;
import com.shuanglin.ai.novel.service.NovelWriteService;
import com.shuanglin.ai.novel.service.NovelScanService.ScanReport;
import com.shuanglin.ai.novel.service.NovelWriteService.ChapterPrompt;
import com.shuanglin.ai.novel.service.NovelWriteService.CharacterState;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

/**
 * 小说知识图谱交互控制器（重构版）
 * 简化API：只保留扫描和续写两大核心功能
 */
@Slf4j
@RestController
@RequestMapping("/api/novel")
public class NovelChatController {

    @Autowired
    private NovelScanService novelScanService;

    @Autowired
    private NovelWriteService novelWriteService;

    // ==================== 核心功能1：小说扫描 ====================

    /**
     * 扫描整本小说
     * 完成：EPUB解析 -> Milvus向量化 -> 实体提取 -> Neo4j知识图谱构建
     */
    @PostMapping("/{bookId}/scan")
    public ApiResponse<ScanReport> scanNovel(
            @PathVariable String bookId,
            @RequestBody ScanRequest request) {
        log.info("收到小说扫描请求，书籍ID: {}, 名称: {}", bookId, request.getBookName());

        // 手动验证
        if (request.getEpubPath() == null || request.getEpubPath().trim().isEmpty()) {
            return ApiResponse.fail("EPUB路径不能为空");
        }
        if (request.getBookName() == null || request.getBookName().trim().isEmpty()) {
            return ApiResponse.fail("书名不能为空");
        }
        if (!request.getEpubPath().toLowerCase().endsWith(".epub")) {
            return ApiResponse.fail("只允许EPUB文件");
        }

        try {
            ScanReport report = novelScanService.scanNovel(
                    request.getEpubPath(),
                    bookId,
                    request.getBookName()
            );
            return ApiResponse.success(report);
        } catch (Exception e) {
            log.error("小说扫描失败", e);
            return ApiResponse.fail("扫描失败: " + e.getMessage());
        }
    }

    // ==================== 核心功能2：章节续写 ====================

    /**
     * 续写新章节（自动模式）
     * 基于前文自动推断续写方向
     */
    @PostMapping("/{bookId}/write/continue")
    public ApiResponse<String> continueChapter(
            @PathVariable String bookId,
            @RequestBody ContinueRequest request) {
        log.info("收到续写请求，书籍ID: {}, 标题: {}", bookId, request.getChapterTitle());

        // 手动验证
        if (request.getChapterTitle() == null || request.getChapterTitle().trim().isEmpty()) {
            return ApiResponse.fail("章节标题不能为空");
        }
        if (request.getChapterTitle().length() > 100) {
            return ApiResponse.fail("章节标题最长100字符");
        }

        try {
            ChapterPrompt prompt = new ChapterPrompt();
            prompt.setChapterTitle(request.getChapterTitle());
            prompt.setRecentChaptersSummary(request.getRecentSummary());
            prompt.setTargetLength(request.getTargetLength() > 0 ? request.getTargetLength() : 3000);

            String content = novelWriteService.continueChapter(bookId, prompt);
            return ApiResponse.success(content);
        } catch (Exception e) {
            log.error("续写失败", e);
            return ApiResponse.fail("续写失败: " + e.getMessage());
        }
    }

    /**
     * 基于概要生成章节
     * 用户提供情节概要，AI展开详细内容
     */
    @PostMapping("/{bookId}/write/outline")
    public ApiResponse<String> writeFromOutline(
            @PathVariable String bookId,
            @RequestBody OutlineRequest request) {
        log.info("收到概要生成请求，书籍ID: {}", bookId);

        // 手动验证
        if (request.getChapterTitle() == null || request.getChapterTitle().trim().isEmpty()) {
            return ApiResponse.fail("章节标题不能为空");
        }
        if (request.getOutline() == null || request.getOutline().trim().isEmpty()) {
            return ApiResponse.fail("情节概要不能为空");
        }

        try {
            ChapterPrompt prompt = new ChapterPrompt();
            prompt.setChapterTitle(request.getChapterTitle());
            prompt.setTargetLength(request.getTargetLength() > 0 ? request.getTargetLength() : 3000);

            String content = novelWriteService.generateFromOutline(bookId, request.getOutline(), prompt);
            return ApiResponse.success(content);
        } catch (Exception e) {
            log.error("生成失败", e);
            return ApiResponse.fail("生成失败: " + e.getMessage());
        }
    }

    // ==================== 辅助功能：知识查询 ====================

    /**
     * 问答查询
     * 基于知识图谱回答关于小说的问题
     */
    @PostMapping("/{bookId}/ask")
    public ApiResponse<String> askQuestion(
            @PathVariable String bookId,
            @RequestBody AskRequest request) {
        log.info("收到问答请求，书籍ID: {}, 问题: {}", bookId, request.getQuestion());

        // 手动验证
        if (request.getQuestion() == null || request.getQuestion().trim().isEmpty()) {
            return ApiResponse.fail("问题不能为空");
        }
        if (request.getQuestion().length() > 500) {
            return ApiResponse.fail("问题最长500字符");
        }

        try {
            String answer = novelWriteService.answerQuestion(bookId, request.getQuestion());
            return ApiResponse.success(answer);
        } catch (Exception e) {
            log.error("问答失败", e);
            return ApiResponse.fail("问答失败: " + e.getMessage());
        }
    }

    /**
     * 查询人物状态
     */
    @GetMapping("/{bookId}/character/{name}/state")
    public ApiResponse<CharacterState> getCharacterState(
            @PathVariable String bookId,
            @PathVariable String name) {
        log.info("查询人物状态，书籍ID: {}, 人物: {}", bookId, name);

        try {
            CharacterState state = novelWriteService.getCharacterState(bookId, name);
            return ApiResponse.success(state);
        } catch (Exception e) {
            log.error("查询失败", e);
            return ApiResponse.fail("查询失败: " + e.getMessage());
        }
    }

    // ==================== 请求/响应类 ====================

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ScanRequest {
        private String epubPath;
        private String bookName;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ContinueRequest {
        private String chapterTitle;
        private String recentSummary;
        private int targetLength;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OutlineRequest {
        private String chapterTitle;
        private String outline;
        private int targetLength;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AskRequest {
        private String question;
    }

    /**
     * 统一API响应
     */
    @Data
    public static class ApiResponse<T> {
        private boolean success;
        private T data;
        private String error;

        public static <T> ApiResponse<T> success(T data) {
            ApiResponse<T> response = new ApiResponse<>();
            response.setSuccess(true);
            response.setData(data);
            return response;
        }

        public static <T> ApiResponse<T> fail(String error) {
            ApiResponse<T> response = new ApiResponse<>();
            response.setSuccess(false);
            response.setError(error);
            return response;
        }
    }
}
