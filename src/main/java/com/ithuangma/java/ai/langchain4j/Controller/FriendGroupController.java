package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Bean.Result;
import com.ithuangma.java.ai.langchain4j.Service.FriendGroupService;
import com.ithuangma.java.ai.langchain4j.Service.FriendGroupService.GroupView;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.List;
import java.util.function.Function;

@RestController
@RequestMapping("/api/v1/friend-groups")
@Tag(name = "好友分组", description = "仅操作登录用户的分组。学习伙伴、兴趣伙伴、运动伙伴、游戏伙伴、其他为固定默认组；全部伙伴为虚拟筛选。")
public class FriendGroupController {
    private final FriendGroupService friendGroupService;

    public FriendGroupController(FriendGroupService friendGroupService) {
        this.friendGroupService = friendGroupService;
    }

    @GetMapping
    @Operation(summary = "获取当前用户分组", description = "首次访问自动创建五个默认组。最多30组（含默认组），只统计当前用户的accepted关系。")
    public Result<List<GroupView>> listGroups(HttpServletRequest request) {
        return execute(request, friendGroupService::listGroups);
    }

    @PostMapping
    @Operation(summary = "创建自定义分组", description = "名称去除首尾空白后为1至20个字符，在当前用户内唯一。")
    public Result<GroupView> createGroup(HttpServletRequest request,
                                          @RequestBody(required = false) GroupNameRequest body) {
        return execute(request, ownerId -> friendGroupService.createGroup(ownerId, body == null ? null : body.name()));
    }

    @PutMapping("/{id}")
    @Operation(summary = "重命名自定义分组", description = "固定默认组不支持重命名。返回更新后的GroupView。")
    public Result<GroupView> renameGroup(HttpServletRequest request, @PathVariable("id") Long groupId,
                                          @RequestBody(required = false) GroupNameRequest body) {
        return execute(request, ownerId -> friendGroupService.renameGroup(
                ownerId, groupId, body == null ? null : body.name()));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "删除自定义分组", description = "仅移除当前用户该分组及成员分组记录，保留伙伴关系；默认组不可删除。")
    public Result<Void> deleteGroup(HttpServletRequest request, @PathVariable("id") Long groupId) {
        return execute(request, ownerId -> {
            friendGroupService.deleteGroup(ownerId, groupId);
            return null;
        });
    }

    @GetMapping("/relation/{relationId}")
    @Operation(summary = "获取伙伴关系的分组ID", description = "关系必须为accepted，且登录用户为关系双方之一。仅返回当前用户的分组。")
    public Result<List<Long>> getRelationGroupIds(HttpServletRequest request,
                                                  @PathVariable Long relationId) {
        return execute(request, ownerId -> friendGroupService.getRelationGroupIds(ownerId, relationId));
    }

    @PutMapping("/relation/{relationId}")
    @Operation(summary = "原子替换伙伴关系分组", description = "groupIds可为空数组，重复ID自动去重；全部ID必须归当前用户。校验失败整批回滚，不影响对方的分组。")
    public Result<Void> replaceRelationGroups(HttpServletRequest request, @PathVariable Long relationId,
                                               @RequestBody(required = false) RelationGroupsRequest body) {
        return execute(request, ownerId -> {
            friendGroupService.replaceRelationGroups(ownerId, relationId, body == null ? null : body.groupIds());
            return null;
        });
    }

    @GetMapping("/{id}/relations")
    @Operation(summary = "获取分组内伙伴关系ID", description = "仅返回当前用户分组中、当前用户为双方之一且状态为accepted的关系ID。")
    public Result<List<Long>> getGroupRelationIds(HttpServletRequest request,
                                                  @PathVariable("id") Long groupId) {
        return execute(request, ownerId -> friendGroupService.getGroupRelationIds(ownerId, groupId));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public Result<Void> invalidRequest() {
        return Result.fail(400, "请求参数格式错误");
    }

    private <Response> Result<Response> execute(HttpServletRequest request, Function<Long, Response> action) {
        try {
            Object userIdAttribute = request.getAttribute("userId");
            if (!(userIdAttribute instanceof Long ownerId) || ownerId <= 0) {
                return Result.fail(401, "请先登录");
            }
            return Result.ok(action.apply(ownerId));
        } catch (BusinessException failure) {
            return Result.fail(failure.getCode(), failure.getMessage());
        } catch (DuplicateKeyException failure) {
            return Result.fail(409, "分组名称或成员已存在，请刷新后重试");
        } catch (Exception failure) {
            return Result.fail(500, "好友分组操作失败");
        }
    }

    public record GroupNameRequest(String name) {
    }

    public record RelationGroupsRequest(List<Long> groupIds) {
    }
}
