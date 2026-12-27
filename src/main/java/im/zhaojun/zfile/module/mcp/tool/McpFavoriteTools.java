package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.core.model.request.PaginationRequest;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.favorite.model.request.FavoriteAddRequest;
import im.zhaojun.zfile.module.favorite.model.request.FavoriteListRequest;
import im.zhaojun.zfile.module.favorite.model.request.FavoriteRemoveRequest;
import im.zhaojun.zfile.module.favorite.service.FavoriteService;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

import static im.zhaojun.zfile.module.mcp.McpInput.input;
import static im.zhaojun.zfile.module.mcp.McpScope.FILE_READ;
import static im.zhaojun.zfile.module.mcp.McpScope.FILE_WRITE;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.*;

@Component
@RequiredArgsConstructor
class McpFavoriteTools implements McpToolContributor {

    private final FavoriteService favorites;

    private final McpRequestBinding binding;

    @Override
    public List<McpToolDefinition> tools() {
        return List.of(
                readTool("favorite_list", "分页查询当前用户的收藏，返回用户可见路径和有效状态",
                        FILE_READ, input()
                                .nonBlankString("storageKey", null)
                                .choiceArray("fields", null, List.of("id", "storageId", "storageKey", "storageName",
                                        "fullPath", "fileName", "fileType", "valid", "createTime"))
                                .bool("includeStorageCounts", "附带当前用户按可见存储源统计的收藏数")
                                .string("keyword", "匹配文件名或路径")
                                .choice("fileType", null, "FILE", "FOLDER")
                                .choice("orderBy", "默认 createTime",
                                        "createTime", "fileName", "fullPath", "fileType", "storageId")
                                .choice("orderDirection", "默认降序", "asc", "desc")
                                .integer("page", "页码，默认 1", 1, Integer.MAX_VALUE)
                                .integer("limit", "每页条数，默认 10", 1, PaginationRequest.DEFAULT_MAX_LIMIT),
                        args -> {
                            var payload = args.deepCopy().without(List.of("includeStorageCounts", "fields"));
                            payload.put("orderBy", switch (args.path("orderBy").stringValue("createTime")) {
                                case "fileName" -> "file_name";
                                case "fullPath" -> "file_path";
                                case "fileType" -> "file_type";
                                case "storageId" -> "storage_id";
                                case "createTime" -> "create_time";
                                default -> throw new IllegalArgumentException();
                            });
                            var request = binding.validated(payload, FavoriteListRequest.class);
                            var result = pageResult(favorites.getFavoritePage(request));
                            if (args.path("includeStorageCounts").asBoolean(false)) {
                                result.set("storageCounts", JsonUtil.toJsonNode(favorites.getFavoriteStorages()));
                            }
                            return projectPage(args, result);
                        }),
                writeTool("favorite_add", "收藏文件或目录，重复收藏返回已有收藏 ID",
                        FILE_WRITE, input()
                                .nonBlankString("storageKey", null)
                                .nonBlankString("fullPath", "用户可见的完整路径，包含文件或目录名")
                                .nonBlankString("fileName", null)
                                .choice("fileType", null, "FILE", "FOLDER")
                                .required("storageKey", "fullPath", "fileName", "fileType"),
                        args -> idResult(favorites.addFavorite(binding.validated(args, FavoriteAddRequest.class)))),
                destructiveWriteTool("favorite_remove", "取消当前用户的一条收藏，保留源文件",
                        FILE_WRITE, input().integer("favoriteId", "收藏 ID", 1, Integer.MAX_VALUE).required("favoriteId"),
                        args -> {
                            favorites.removeFavorite(binding.validated(args, FavoriteRemoveRequest.class));
                            return ok();
                        }),
                destructiveWriteTool("favorite_clear_invalid", "清除当前用户已确认失效的收藏，保留无法确认的条目及源文件",
                        FILE_WRITE, input(), args -> Map.of("deletedCount", favorites.clearInvalidFavorites())));
    }

}