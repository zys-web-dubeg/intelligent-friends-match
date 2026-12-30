package com.ithuangma.java.ai.langchain4j.Service;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public interface FriendGroupService {
    List<GroupView> listGroups(Long ownerId);

    GroupView createGroup(Long ownerId, String name);

    GroupView renameGroup(Long ownerId, Long groupId, String name);

    void deleteGroup(Long ownerId, Long groupId);

    List<Long> getRelationGroupIds(Long ownerId, Long relationId);

    void replaceRelationGroups(Long ownerId, Long relationId, List<Long> groupIds);

    List<Long> getGroupRelationIds(Long ownerId, Long groupId);

    @Schema(description = "好友分组。默认五组使用真实ID，固定名称且不可删除；全部伙伴为前端虚拟筛选。memberCount仅统计当前用户的accepted关系。")
    record GroupView(Long id, String name, int sortOrder, long memberCount,
                     @JsonProperty("isDefault") boolean isDefault) {
    }
}
