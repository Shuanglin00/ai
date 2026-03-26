package com.shuanglin.ai.langchain4j.repository;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.shuanglin.ai.config.initializer.MetadataCollectionInitializer;
import com.shuanglin.dao.milvus.MetadataCollectionEntity;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.service.vector.request.DeleteReq;
import io.milvus.v2.service.vector.request.InsertReq;
import io.milvus.v2.service.vector.request.SearchReq;
import io.milvus.v2.service.vector.request.data.FloatVec;
import io.milvus.v2.service.vector.response.InsertResp;
import io.milvus.v2.service.vector.response.SearchResp;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Metadata Collection Repository
 * 统一存储消息、小说设定、文档等元数据
 */
@Slf4j
@Repository
public class MetadataCollectionRepository {

    @Resource
    private MilvusClientV2 milvusClient;

    @Resource
    private Gson gson;

    /**
     * 插入元数据实体
     *
     * @param entity 元数据实体
     */
    public void insert(MetadataCollectionEntity entity) {
        JsonObject jsonObject = convertToJsonObject(entity);
        InsertReq insertRequest = InsertReq.builder()
                .data(Collections.singletonList(jsonObject))
                .collectionName(MetadataCollectionInitializer.METADATA_COLLECTION_NAME)
                .build();
        InsertResp insertResp = milvusClient.insert(insertRequest);
        log.debug("Inserted {} entities into metadata collection", insertResp.getInsertCnt());
    }

    /**
     * 搜索元数据
     *
     * @param floats         查询向量
     * @param topK           返回数量
     * @param categoryLevel1 一级分类过滤
     * @param categoryLevel2 二级分类过滤
     * @param categoryLevel3 三级分类过滤
     * @return 搜索结果
     */
    public List<SearchResp.SearchResult> search(List<Float> floats, int topK,
                                                  String categoryLevel1, String categoryLevel2, String categoryLevel3) {
        SearchReq.SearchReqBuilder builder = SearchReq.builder()
                .collectionName(MetadataCollectionInitializer.METADATA_COLLECTION_NAME)
                .data(Collections.singletonList(new FloatVec(floats)))
                .topK(topK);

        // 构建过滤表达式
        List<String> filters = new ArrayList<>();
        if (categoryLevel1 != null && !categoryLevel1.isEmpty()) {
            filters.add("categoryLevel1 == '" + categoryLevel1 + "'");
        }
        if (categoryLevel2 != null && !categoryLevel2.isEmpty()) {
            filters.add("categoryLevel2 == '" + categoryLevel2 + "'");
        }
        if (categoryLevel3 != null && !categoryLevel3.isEmpty()) {
            filters.add("categoryLevel3 == '" + categoryLevel3 + "'");
        }

        if (!filters.isEmpty()) {
            builder.filter(String.join(" and ", filters));
        }

        SearchResp searchResp = milvusClient.search(builder.build());
        return searchResp.getSearchResults().stream()
                .flatMap(List::stream)
                .collect(Collectors.toList());
    }

    /**
     * 根据业务ID删除元数据
     *
     * @param businessCode 业务关联ID
     */
    public void deleteByBusinessCode(String businessCode) {
        DeleteReq deleteReq = DeleteReq.builder()
                .collectionName(MetadataCollectionInitializer.METADATA_COLLECTION_NAME)
                .filter("businessCode == '" + businessCode + "'")
                .build();
        milvusClient.delete(deleteReq);
    }

    /**
     * 根据分类删除元数据
     *
     * @param categoryLevel1 一级分类
     * @param categoryLevel2 二级分类（可选）
     * @param categoryLevel3 三级分类（可选）
     */
    public void deleteByCategory(String categoryLevel1, String categoryLevel2, String categoryLevel3) {
        List<String> filters = new ArrayList<>();
        filters.add("categoryLevel1 == '" + categoryLevel1 + "'");

        if (categoryLevel2 != null && !categoryLevel2.isEmpty()) {
            filters.add("categoryLevel2 == '" + categoryLevel2 + "'");
        }
        if (categoryLevel3 != null && !categoryLevel3.isEmpty()) {
            filters.add("categoryLevel3 == '" + categoryLevel3 + "'");
        }

        DeleteReq deleteReq = DeleteReq.builder()
                .collectionName(MetadataCollectionInitializer.METADATA_COLLECTION_NAME)
                .filter(String.join(" and ", filters))
                .build();
        milvusClient.delete(deleteReq);
    }

    /**
     * 将实体转换为 JsonObject
     */
    private JsonObject convertToJsonObject(MetadataCollectionEntity entity) {
        JsonObject jsonObject = new JsonObject();
        jsonObject.addProperty("id", entity.getId());
        jsonObject.addProperty("businessCode", entity.getBusinessCode());
        jsonObject.addProperty("categoryLevel1", entity.getCategoryLevel1());
        jsonObject.addProperty("categoryLevel2", entity.getCategoryLevel2());
        jsonObject.addProperty("categoryLevel3", entity.getCategoryLevel3());
        jsonObject.addProperty("title", entity.getTitle());
        jsonObject.addProperty("content", entity.getContent());
        jsonObject.addProperty("metadata", entity.getMetadata());
        jsonObject.addProperty("createTime", entity.getCreateTime());

        // 向量需要特殊处理：将 float[] 转换为 List<Float>
        if (entity.getContentVector() != null) {
            List<Float> vectorList = new ArrayList<>();
            for (float v : entity.getContentVector()) {
                vectorList.add(v);
            }
            jsonObject.add("vector", gson.toJsonTree(vectorList));
        }

        return jsonObject;
    }
}
