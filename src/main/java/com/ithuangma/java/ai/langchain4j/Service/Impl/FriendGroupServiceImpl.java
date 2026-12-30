package com.ithuangma.java.ai.langchain4j.Service.Impl;

import com.ithuangma.java.ai.langchain4j.Service.FriendGroupService;
import com.ithuangma.java.ai.langchain4j.entity.FriendGroup;
import com.ithuangma.java.ai.langchain4j.entity.FriendGroupMember;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.mapper.FriendGroupMapper;
import com.ithuangma.java.ai.langchain4j.mapper.FriendGroupMemberMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Service
@Transactional(rollbackFor = Exception.class)
public class FriendGroupServiceImpl implements FriendGroupService {
    private static final int MAX_GROUPS = 30;
    private static final List<DefaultGroup> DEFAULT_GROUPS = List.of(
            new DefaultGroup("study", "学习伙伴", 0),
            new DefaultGroup("hobby", "兴趣伙伴", 1),
            new DefaultGroup("sports", "运动伙伴", 2),
            new DefaultGroup("game", "游戏伙伴", 3),
            new DefaultGroup("other", "其他", 4));

    private final FriendGroupMapper friendGroupMapper;
    private final FriendGroupMemberMapper friendGroupMemberMapper;

    public FriendGroupServiceImpl(FriendGroupMapper friendGroupMapper,
                                  FriendGroupMemberMapper friendGroupMemberMapper) {
        this.friendGroupMapper = friendGroupMapper;
        this.friendGroupMemberMapper = friendGroupMemberMapper;
    }

    @Override
    public List<GroupView> listGroups(Long ownerId) {
        List<FriendGroup> groups = initializeAndLockGroups(ownerId);
        Map<Long, Long> memberCounts = acceptedMemberCounts(ownerId);
        return groups.stream()
                .sorted(Comparator.comparing(FriendGroup::getSortOrder).thenComparing(FriendGroup::getId))
                .map(group -> toView(group, memberCounts.getOrDefault(group.getId(), 0L)))
                .toList();
    }

    @Override
    public GroupView createGroup(Long ownerId, String name) {
        String normalizedName = normalizeName(name);
        List<FriendGroup> groups = initializeAndLockGroups(ownerId);
        if (groups.size() >= MAX_GROUPS) {
            throw failure(400, "每个用户最多30个分组（含默认分组）");
        }
        requireAvailableName(ownerId, normalizedName, null);
        int sortOrder = groups.stream().mapToInt(FriendGroup::getSortOrder).max().orElse(-1) + 1;
        FriendGroup group = FriendGroup.builder()
                .ownerId(ownerId)
                .name(normalizedName)
                .sortOrder(sortOrder)
                .isDefault(false)
                .build();
        insertGroup(group);
        return toView(group, 0L);
    }

    @Override
    public GroupView renameGroup(Long ownerId, Long groupId, String name) {
        requirePositiveId(groupId, "分组ID");
        String normalizedName = normalizeName(name);
        FriendGroup group = requireOwnedGroup(initializeAndLockGroups(ownerId), groupId);
        requireCustomGroup(group);
        requireAvailableName(ownerId, normalizedName, groupId);
        if (!group.getName().equals(normalizedName)) {
            if (friendGroupMapper.renameCustomGroup(ownerId, groupId, normalizedName) != 1) {
                throw failure(409, "分组已变更，请刷新后重试");
            }
            group.setName(normalizedName);
        }
        return toView(group, acceptedMemberCounts(ownerId).getOrDefault(groupId, 0L));
    }

    @Override
    public void deleteGroup(Long ownerId, Long groupId) {
        requirePositiveId(groupId, "分组ID");
        FriendGroup group = requireOwnedGroup(initializeAndLockGroups(ownerId), groupId);
        requireCustomGroup(group);
        friendGroupMemberMapper.deleteByOwnerAndGroup(ownerId, groupId);
        if (friendGroupMapper.deleteCustomGroup(ownerId, groupId) != 1) {
            throw failure(409, "分组已变更，请刷新后重试");
        }
    }

    @Override
    public List<Long> getRelationGroupIds(Long ownerId, Long relationId) {
        requirePositiveId(relationId, "关系ID");
        initializeAndLockGroups(ownerId);
        requireAcceptedRelation(ownerId, relationId);
        return friendGroupMemberMapper.findGroupIdsForRelation(ownerId, relationId);
    }

    @Override
    public void replaceRelationGroups(Long ownerId, Long relationId, List<Long> groupIds) {
        requirePositiveId(relationId, "关系ID");
        Set<Long> requestedGroupIds = normalizeGroupIds(groupIds);
        List<FriendGroup> groups = initializeAndLockGroups(ownerId);
        requireAcceptedRelation(ownerId, relationId);
        Set<Long> ownedGroupIds = groups.stream().map(FriendGroup::getId).collect(Collectors.toSet());
        if (!ownedGroupIds.containsAll(requestedGroupIds)) {
            throw failure(404, "分组不存在或无权访问");
        }
        Set<Long> currentGroupIds = new TreeSet<>(
                friendGroupMemberMapper.findGroupIdsForRelation(ownerId, relationId));
        if (currentGroupIds.equals(requestedGroupIds)) {
            return;
        }
        friendGroupMemberMapper.deleteByOwnerAndRelation(ownerId, relationId);
        for (Long groupId : requestedGroupIds) {
            FriendGroupMember membership = FriendGroupMember.builder()
                    .ownerId(ownerId)
                    .groupId(groupId)
                    .relationId(relationId)
                    .build();
            if (friendGroupMemberMapper.insert(membership) != 1) {
                throw failure(500, "保存好友分组失败");
            }
        }
    }

    @Override
    public List<Long> getGroupRelationIds(Long ownerId, Long groupId) {
        requirePositiveId(groupId, "分组ID");
        requireOwnedGroup(initializeAndLockGroups(ownerId), groupId);
        return friendGroupMemberMapper.findRelationIdsForGroup(ownerId, groupId);
    }

    private List<FriendGroup> initializeAndLockGroups(Long ownerId) {
        if (ownerId == null || ownerId <= 0 || friendGroupMapper.lockOwner(ownerId) == null) {
            throw failure(401, "请先登录");
        }
        List<FriendGroup> groups = new ArrayList<>(friendGroupMapper.lockGroupsByOwner(ownerId));
        Set<String> initializedKeys = groups.stream()
                .map(FriendGroup::getDefaultKey)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        for (DefaultGroup defaultGroup : DEFAULT_GROUPS) {
            if (initializedKeys.contains(defaultGroup.key())) {
                continue;
            }
            requireAvailableName(ownerId, defaultGroup.name(), null);
            FriendGroup group = FriendGroup.builder()
                    .ownerId(ownerId)
                    .name(defaultGroup.name())
                    .sortOrder(defaultGroup.sortOrder())
                    .isDefault(true)
                    .defaultKey(defaultGroup.key())
                    .build();
            insertGroup(group);
            groups.add(group);
        }
        return groups;
    }

    private void insertGroup(FriendGroup group) {
        if (friendGroupMapper.insert(group) != 1) {
            throw failure(500, "保存好友分组失败");
        }
    }

    private void requireAvailableName(Long ownerId, String name, Long currentGroupId) {
        Long existingGroupId = friendGroupMapper.findNameForUpdate(ownerId, name);
        if (existingGroupId != null && !existingGroupId.equals(currentGroupId)) {
            throw failure(409, "分组名称已存在");
        }
    }

    private FriendGroup requireOwnedGroup(List<FriendGroup> groups, Long groupId) {
        return groups.stream()
                .filter(group -> groupId.equals(group.getId()))
                .findFirst()
                .orElseThrow(() -> failure(404, "分组不存在或无权访问"));
    }

    private void requireCustomGroup(FriendGroup group) {
        if (Boolean.TRUE.equals(group.getIsDefault()) || group.getDefaultKey() != null) {
            throw failure(403, "默认分组名称固定，不支持重命名或删除");
        }
    }

    private void requireAcceptedRelation(Long ownerId, Long relationId) {
        if (friendGroupMemberMapper.lockAcceptedRelation(ownerId, relationId) == null) {
            throw failure(404, "已接受的伙伴关系不存在或无权访问");
        }
    }

    private Map<Long, Long> acceptedMemberCounts(Long ownerId) {
        Map<Long, Long> memberCounts = new HashMap<>();
        for (FriendGroupMemberMapper.GroupMemberCount memberCount
                : friendGroupMemberMapper.countAcceptedMembers(ownerId)) {
            memberCounts.put(memberCount.getGroupId(), memberCount.getMemberCount());
        }
        return memberCounts;
    }

    private String normalizeName(String name) {
        if (name == null) {
            throw failure(400, "分组名称不能为空");
        }
        String normalizedName = name.strip();
        int characterCount = normalizedName.codePointCount(0, normalizedName.length());
        if (characterCount < 1 || characterCount > 20) {
            throw failure(400, "分组名称需为1至20个字符");
        }
        if ("全部伙伴".equals(normalizedName)) {
            throw failure(400, "全部伙伴为虚拟筛选，不能创建为分组");
        }
        return normalizedName;
    }

    private Set<Long> normalizeGroupIds(List<Long> groupIds) {
        if (groupIds == null || groupIds.size() > MAX_GROUPS) {
            throw failure(400, "groupIds必须提供，且最多包含30个分组ID");
        }
        Set<Long> normalizedGroupIds = new TreeSet<>();
        for (Long groupId : groupIds) {
            requirePositiveId(groupId, "分组ID");
            normalizedGroupIds.add(groupId);
        }
        return normalizedGroupIds;
    }

    private void requirePositiveId(Long identifier, String label) {
        if (identifier == null || identifier <= 0) {
            throw failure(400, label + "必须为正整数");
        }
    }

    private GroupView toView(FriendGroup group, long memberCount) {
        return new GroupView(group.getId(), group.getName(), group.getSortOrder(), memberCount,
                Boolean.TRUE.equals(group.getIsDefault()));
    }

    private static BusinessException failure(int code, String message) {
        return new BusinessException(message, code, "");
    }

    private record DefaultGroup(String key, String name, int sortOrder) {
    }
}
