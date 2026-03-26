package com.shuanglin.ai.rag.document.reader;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

@Slf4j
@Component
public class TxtReader implements DocumentReader {

    @Override
    public boolean supports(File file) {
        return file != null && file.getName().toLowerCase().endsWith(".txt");
    }

    @Override
    public String read(File file) throws IOException {
        log.info("Reading TXT file: {}", file.getAbsolutePath());
        return Files.readString(file.toPath(), StandardCharsets.UTF_8);
    }

    @Override
    public String[] getSupportedExtensions() {
        return new String[]{".txt"};
    }
}
