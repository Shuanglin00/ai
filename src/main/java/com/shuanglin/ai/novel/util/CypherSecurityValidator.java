package com.shuanglin.ai.novel.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Cypher语句安全验证器
 * 用于验证LLM生成的Cypher语句，防止注入攻击
 */
@Slf4j
@Component
public class CypherSecurityValidator {

    /**
     * 允许的操作类型（白名单）
     */
    private static final Set<String> ALLOWED_OPERATIONS = new HashSet<>(Arrays.asList(
            "CREATE", "MERGE", "MATCH", "SET", "REMOVE", "DELETE", "DETACH"
    ));

    /**
     * 禁止的危险操作（黑名单）
     */
    private static final Set<String> DANGEROUS_PATTERNS = new HashSet<>(Arrays.asList(
            "DROP", "DROP INDEX", "DROP CONSTRAINT",
            "CALL", "CALL db", "CALL apoc",
            "LOAD CSV", "LOAD", "IMPORT",
            "REMOVE DATABASE", "DROP DATABASE", "CREATE DATABASE",
            "REMOVE USER", "DROP USER", "CREATE USER",
            "REMOVE ROLE", "DROP ROLE", "CREATE ROLE",
            "GRANT", "DENY", "REVOKE", "PRIVILEGES"
    ));

    /**
     * 只允许节点和关系的DELETE，不允许全局删除
     */
    private static final Pattern SAFE_DELETE_PATTERN = Pattern.compile(
            "DELETE\\s+(\\w+|\\(\\w+\\)|\\[\\w+\\])",
            Pattern.CASE_INSENSITIVE
    );

    /**
     * 全局删除模式（危险）
     */
    private static final Pattern DANGEROUS_DELETE_PATTERN = Pattern.compile(
            "(DETACH\\s+)?DELETE\\s+(n|\\*|\\w+\\s*,\\s*\\w+)",
            Pattern.CASE_INSENSITIVE
    );

    /**
     * 验证Cypher语句是否安全
     *
     * @param cypher Cypher语句
     * @return 验证结果
     */
    public ValidationResult validate(String cypher) {
        if (cypher == null || cypher.trim().isEmpty()) {
            return ValidationResult.valid();
        }

        String normalizedCypher = cypher.toUpperCase().trim();

        // 检查危险模式
        for (String pattern : DANGEROUS_PATTERNS) {
            if (normalizedCypher.contains(pattern.toUpperCase())) {
                return ValidationResult.invalid("检测到危险操作: " + pattern);
            }
        }

        // 检查是否是全局删除
        if (containsDangerousDelete(cypher)) {
            return ValidationResult.invalid("检测到全局删除操作，只允许删除特定节点或关系");
        }

        // 验证只包含允许的操作
        List<String> statements = splitStatements(cypher);
        for (String statement : statements) {
            ValidationResult result = validateStatement(statement);
            if (!result.isValid()) {
                return result;
            }
        }

        return ValidationResult.valid();
    }

    /**
     * 安全执行Cypher前的预检查
     * 检查Cypher是否符合预期的模式
     *
     * @param cypher Cypher语句
     * @return 检查结果
     */
    public ValidationResult validateForKnowledgeGraph(String cypher) {
        // 先进行基本验证
        ValidationResult basicResult = validate(cypher);
        if (!basicResult.isValid()) {
            return basicResult;
        }

        // 知识图谱场景的额外限制
        String normalized = cypher.toUpperCase();

        // 只允许特定的节点标签
        Set<String> allowedLabels = new HashSet<>(Arrays.asList(
                "ENTITY", "EVENT", "STATE", "CHAPTER", "CHARACTER"
        ));

        // 检查是否有意外的标签
        Pattern labelPattern = Pattern.compile(":(\\w+)", Pattern.CASE_INSENSITIVE);
        java.util.regex.Matcher matcher = labelPattern.matcher(cypher);
        while (matcher.find()) {
            String label = matcher.group(1).toUpperCase();
            if (!allowedLabels.contains(label)) {
                // 允许带前缀的标签，如 Entity:Character
                if (!label.contains("ENTITY") && !label.contains("EVENT") &&
                        !label.contains("STATE") && !label.contains("CHAPTER")) {
                    log.warn("检测到非标准标签: {}", label);
                }
            }
        }

        return ValidationResult.valid();
    }

    /**
     * 验证单条语句
     */
    private ValidationResult validateStatement(String statement) {
        String normalized = statement.toUpperCase().trim();

        // 空语句
        if (normalized.isEmpty()) {
            return ValidationResult.valid();
        }

        // 检查是否以允许的操作开头
        boolean startsWithAllowed = false;
        for (String op : ALLOWED_OPERATIONS) {
            if (normalized.startsWith(op)) {
                startsWithAllowed = true;
                break;
            }
        }

        if (!startsWithAllowed) {
            // 检查是否是注释或空语句
            if (normalized.startsWith("//") || normalized.startsWith("/*")) {
                return ValidationResult.valid();
            }
            return ValidationResult.invalid("语句必须以允许的操作开头: " + statement.substring(0, Math.min(50, statement.length())));
        }

        return ValidationResult.valid();
    }

    /**
     * 检查是否包含危险的全局删除
     */
    private boolean containsDangerousDelete(String cypher) {
        String normalized = cypher.toUpperCase();

        // 检查DETACH DELETE
        if (normalized.contains("DETACH DELETE")) {
            // 只允许 DETACH DELETE n 这种形式，不允许 DETACH DELETE *
            if (normalized.contains("DELETE *") || normalized.contains("DELETE n,")) {
                return true;
            }
        }

        // 检查全局DELETE
        if (DANGEROUS_DELETE_PATTERN.matcher(cypher).find()) {
            // 进一步检查是否是安全的单节点删除
            return !SAFE_DELETE_PATTERN.matcher(cypher).matches();
        }

        return false;
    }

    /**
     * 分割Cypher语句
     */
    private List<String> splitStatements(String cypher) {
        // 按分号分割，但保留CREATE/MERGE/MATCH前缀
        return Arrays.asList(cypher.split(";\\s*(?=(CREATE|MERGE|MATCH|SET|REMOVE|DELETE|DETACH|//|/\\*|$))"));
    }

    /**
     * 清理和规范化Cypher
     */
    public String sanitize(String cypher) {
        if (cypher == null) {
            return "";
        }

        // 移除潜在的注释注入
        String sanitized = cypher
                .replaceAll("(?i)\\s*/\\*.*?\\*/\\s*", " ")  // 块注释
                .replaceAll("(?m)^\\s*//.*$", "")           // 行注释
                .trim();

        return sanitized;
    }

    /**
     * 验证结果类
     */
    public static class ValidationResult {
        private final boolean valid;
        private final String message;

        private ValidationResult(boolean valid, String message) {
            this.valid = valid;
            this.message = message;
        }

        public static ValidationResult valid() {
            return new ValidationResult(true, null);
        }

        public static ValidationResult invalid(String message) {
            return new ValidationResult(false, message);
        }

        public boolean isValid() {
            return valid;
        }

        public String getMessage() {
            return message;
        }
    }
}
