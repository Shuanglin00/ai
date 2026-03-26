package com.shuanglin.ai.service;

import cn.hutool.core.util.IdUtil;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.shuanglin.ai.config.properties.MilvusProperties;
import com.shuanglin.dao.milvus.MessageEmbeddingEntity;
import com.shuanglin.ai.utils.FileReadUtil;
import com.shuanglin.common.utils.ProjectReaderUtil;
import com.shuanglin.dao.message.MessageStoreEntity;
import com.shuanglin.enums.MongoDBConstant;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.service.vector.request.InsertReq;
import io.milvus.v2.service.vector.request.UpsertReq;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Document processing service
 * Handles document parsing, embedding generation and storage
 */
@Service
@Slf4j
@Lazy
public class DocumentService {

	@Resource
	MilvusClientV2 milvusClientV2;

	@Autowired
	@Qualifier("langchain4jEmbeddingModel")
	EmbeddingModel embeddingModel;

	@Resource
	MongoTemplate mongoTemplate;

	@Resource
	Gson gson;

	@Resource
	MilvusProperties milvusProperties;

	/**
	 * Read a single file and process it as a whole, generating embeddings and storing.
	 *
	 * @param params HttpRequest object for getting sender and groupId.
	 * @param file   File object to read.
	 * @return Default collection name.
	 */
	public String readFile(JsonObject params, File file) {
		if (file == null || !file.exists()) {
			log.error("Attempted to read empty or non-existent file: {}", file != null ? file.getAbsolutePath() : "null");
			return milvusProperties.getCollectionName();
		}

		// Check if it's a ZIP file, if so, call processZipFile
		if (file.getName().toLowerCase().endsWith(".zip")) {
			log.info("Detected ZIP file, calling processZipFile: {}", file.getAbsolutePath());
			return processZipFile(params, file);
		}

		// If it's a regular file (txt, java, etc.), process as single file
		try {
			String fileContent = FileReadUtil.readFileContent(file);
			log.info("Successfully read single file content, path: {}", file.getAbsolutePath());
			processSingleContent(params, fileContent, file.getName());
		} catch (IOException | InvalidFormatException e) {
			log.error("Error reading single file {}: {}", file.getAbsolutePath(), e.getMessage(), e);
		}
		return milvusProperties.getCollectionName();
	}

	/**
	 * Process the given string as a whole document, generating embeddings and storing.
	 * @param params HttpRequest object.
	 * @param str    Document string to process.
	 */
	public void read(JsonObject params, String str) {
		processSingleContent(params, str, "string_content");
	}

	/**
	 * Process all text files in a ZIP file, treating each file as an independent text segment.
	 *
	 * @param params HttpRequest object.
	 * @param zipFile ZIP file to read.
	 * @return Default collection name.
	 */
	public String processZipFile(JsonObject params, File zipFile) {

		List<JsonObject> milvusInsertData = new ArrayList<>();
		List<MessageStoreEntity> mongoUpsertData = new ArrayList<>();

		try (ZipFile zip = new ZipFile(zipFile)) {
			Enumeration<? extends ZipEntry> entries = zip.entries();

			while (entries.hasMoreElements()) {
				ZipEntry entry = entries.nextElement();

				if (!entry.isDirectory()) {
					String entryName = entry.getName();
					String lowerCaseEntryName = entryName.toLowerCase();

					if (ProjectReaderUtil.isTextFile(entryName, lowerCaseEntryName)) {
						log.info("Processing text file in ZIP: {}", entryName);

						String fileContent;
						try (InputStream entryInputStream = zip.getInputStream(entry)) {
							fileContent = new String(entryInputStream.readAllBytes(), StandardCharsets.UTF_8);
						} catch (IOException e) {
							log.error("Error reading ZIP file {}: {}", entryName, e.getMessage(), e);
							continue;
						}

						if (fileContent.trim().isEmpty()) {
							log.warn("File {} is empty, skipping.", entryName);
							continue;
						}

						processSingleContent(params, fileContent, entryName, milvusInsertData, mongoUpsertData);

					} else {
						log.debug("Skipping non-text file: {}", entryName);
					}
				}
			}
		} catch (IOException e) {
			log.error("Error reading ZIP file {}: {}", zipFile.getAbsolutePath(), e.getMessage(), e);
			return milvusProperties.getCollectionName();
		}

		// Batch insert to Milvus
		if (!milvusInsertData.isEmpty()) {
			try {
				log.info("Batch inserting {} files to Milvus collection: {}", milvusInsertData.size(), milvusProperties.getCollectionName());
				milvusClientV2.insert(InsertReq.builder()
						.collectionName(milvusProperties.getCollectionName())
						.data(milvusInsertData)
						.build());
				log.info("Successfully batch inserted {} files to Milvus.", milvusInsertData.size());
			} catch (Exception e) {
				log.error("Batch insert to Milvus failed: {}", e.getMessage(), e);
			}
		}

		// Batch insert/update MongoDB
		if (!mongoUpsertData.isEmpty()) {
			try {
				log.info("Batch upserting {} records to MongoDB.", mongoUpsertData.size());
				for (MessageStoreEntity message : mongoUpsertData) {
					Query query = new Query(Criteria.where("id").is(message.getId()));
					Update update = new Update()
							.set("content", message.getContent())
							.set("id", message.getId())
							.set("lastChatTime", message.getLastChatTime());
					mongoTemplate.upsert(query, update, MessageStoreEntity.class);
				}
				log.info("Successfully batch upserted {} records to MongoDB.", mongoUpsertData.size());
			} catch (Exception e) {
				log.error("Batch upsert to MongoDB failed: {}", e.getMessage(), e);
			}
		}

		return milvusProperties.getCollectionName();
	}

	/**
	 * Generic method to process single text content, generate embeddings and store.
	 */
	private void processSingleContent(JsonObject params, String content, String contentIdentifier) {
		List<JsonObject> milvusInsertData = new ArrayList<>();
		List<MessageStoreEntity> mongoUpsertData = new ArrayList<>();
		processSingleContent(params, content, contentIdentifier, milvusInsertData, mongoUpsertData);

		if (!milvusInsertData.isEmpty()) {
			try {
				log.info("Batch inserting {} records to Milvus collection: {}", milvusInsertData.size(), milvusProperties.getCollectionName());
				milvusClientV2.upsert(UpsertReq.builder().collectionName(milvusProperties.getCollectionName()).data(milvusInsertData).build());
				log.info("Successfully batch inserted data to Milvus.");
			} catch (Exception e) {
				log.error("Batch insert to Milvus failed: {}", e.getMessage(), e);
			}
		}

		if (!mongoUpsertData.isEmpty()) {
			try {
				log.info("Batch upserting {} records to MongoDB.", mongoUpsertData.size());
				for (MessageStoreEntity message : mongoUpsertData) {
					Query query = new Query(Criteria.where("id").is(message.getId()));
					Update update = new Update()
							.set("content", message.getContent())
							.set("id", message.getId())
							.set("lastChatTime", message.getLastChatTime());
					mongoTemplate.upsert(query, update, MessageStoreEntity.class);
				}
				log.info("Successfully batch upserted data to MongoDB.");
			} catch (Exception e) {
				log.error("Batch upsert to MongoDB failed: {}", e.getMessage(), e);
			}
		}
	}

	/**
	 * Core method to process single text content.
	 */
	private void processSingleContent(JsonObject params, String content, String contentIdentifier, List<JsonObject> milvusInsertData, List<MessageStoreEntity> mongoUpsertData) {
		if (content == null || content.trim().isEmpty()) {
			log.warn("Content is empty, cannot process: {}", contentIdentifier);
			return;
		}

		// Generate unique ID for each file (memoryId)
		String segmentId = IdUtil.getSnowflake().nextIdStr();

		// Create TextSegment to wrap entire content
		TextSegment textSegment = TextSegment.from(content);

		// 1. Generate embedding vector
		log.debug("Generating embedding for content '{}'...", contentIdentifier);
		float[] vector = embeddingModel.embed(textSegment).content().vector();
		MessageEmbeddingEntity embeddingEntity = gson.fromJson(params, MessageEmbeddingEntity.class);
		embeddingEntity.setEmbeddings(vector);
		embeddingEntity.setStoreType(MongoDBConstant.StoreType.document.name());
		embeddingEntity.setStoreId(segmentId);
		embeddingEntity.setId(IdUtil.getSnowflakeNextIdStr());

		// 2. Prepare Milvus insert data
		JsonObject milvusObject = gson.toJsonTree(embeddingEntity).getAsJsonObject();
		milvusInsertData.add(milvusObject);

		// 3. Prepare MongoDB insert/update data
		MessageStoreEntity dbMessage = gson.fromJson(params, MessageStoreEntity.class);
		dbMessage.setId(segmentId);
		dbMessage.setContent(content);
		dbMessage.setLastChatTime(System.currentTimeMillis());
		mongoUpsertData.add(dbMessage);
	}
}
