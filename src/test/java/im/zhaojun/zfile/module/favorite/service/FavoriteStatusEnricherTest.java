package im.zhaojun.zfile.module.favorite.service;

import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.user.context.UserExecutionContext;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link FavoriteStatusEnricher} 收藏状态回填单元测试。
 *
 * @author zhaojun
 */
@DisplayName("FavoriteStatusEnricher 收藏状态回填测试")
class FavoriteStatusEnricherTest {

    private FavoriteQueryService favoriteQueryService;

    private FavoriteStatusEnricher enricher;

    @BeforeEach
    void setUp() {
        favoriteQueryService = mock(FavoriteQueryService.class);
        enricher = new FavoriteStatusEnricher(favoriteQueryService);
    }

    @Test
    @DisplayName("登录用户按存储源内绝对路径批量查询并回填收藏状态")
    void enrich_authenticatedUser_queriesPathsAndFillsStatus() {
        FileItemResult favorited = fileItem("a.txt", "/docs/");
        FileItemResult notFavorited = fileItem("b.txt", "/docs/");
        List<FileItemResult> items = List.of(favorited, notFavorited);
        String userRootPath = "/team";
        when(favoriteQueryService.findIdsByPaths(100, 7, List.of("/team/docs/a.txt", "/team/docs/b.txt")))
                .thenReturn(Map.of("/team/docs/a.txt", 42));

        UserExecutionContext.runAs(100, () -> {
            enricher.enrich(7, userRootPath, items);
            return null;
        });

        assertEquals(42, favorited.getFavoriteId());
        assertTrue(favorited.getFavorited());
        assertNull(notFavorited.getFavoriteId());
        assertFalse(notFavorited.getFavorited());
    }

    @Test
    @DisplayName("匿名用户不查询收藏状态")
    void enrich_anonymousUser_skipsQuery() {
        UserExecutionContext.runAs(UserConstant.ANONYMOUS_ID,
                () -> {
                    enricher.enrich(7, "/team", List.of(fileItem("a.txt", "/docs/")));
                    return null;
                });

        verifyNoInteractions(favoriteQueryService);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("invalidInputs")
    @DisplayName("存储源或文件列表无效时不查询收藏状态")
    void enrich_invalidInput_skipsQuery(String name, Integer storageId, List<FileItemResult> items) {
        UserExecutionContext.runAs(100, () -> {
            enricher.enrich(storageId, "/team", items);
            return null;
        });

        verifyNoInteractions(favoriteQueryService);
    }

    static Stream<Arguments> invalidInputs() {
        FileItemResult item = new FileItemResult();
        item.setName("a.txt");
        item.setPath("/docs/");
        item.setType(FileTypeEnum.FILE);
        return Stream.of(
                Arguments.of("存储源为空", null, List.of(item)),
                Arguments.of("文件列表为 null", 7, null),
                Arguments.of("文件列表为空", 7, List.of()));
    }

    private FileItemResult fileItem(String name, String path) {
        FileItemResult item = new FileItemResult();
        item.setName(name);
        item.setPath(path);
        item.setType(FileTypeEnum.FILE);
        return item;
    }

}