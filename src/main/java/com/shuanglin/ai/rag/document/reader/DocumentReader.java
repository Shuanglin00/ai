package com.shuanglin.ai.rag.document.reader;

import java.io.File;
import java.io.IOException;

/**
 * 文档读取器接口
 */
public interface DocumentReader {

    /**
     * 检查是否支持该文件类型
     */
    boolean supports(File file);

    /**
     * 读取文件内容
     */
    String read(File file) throws IOException;

    /**
     * 获取支持的文件扩展名
     */
    String[] getSupportedExtensions();
}
