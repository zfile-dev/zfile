package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.request.operator.BatchMoveOrCopyFileRequest;
import im.zhaojun.zfile.module.storage.model.result.operator.BatchOperatorResult;
import im.zhaojun.zfile.module.storage.service.impl.Open115ServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BatchFileOperationServiceTest {

    @Mock
    private FileOperationOrchestrator orchestrator;

    @Mock
    private Open115ServiceImpl driver;

    @InjectMocks
    private BatchFileOperationService service;

    @Test
    void sameNameMovesKeepInputOrderAcrossValidationAndDriverResults() {
        var request = new BatchMoveOrCopyFileRequest();
        request.setPath("/a");
        request.setTargetPath("/b");
        request.setNameList(List.of("one", "", "three"));
        request.setTargetNameList(request.getNameList());
        when(orchestrator.moveBatch(driver, driver, "/a", List.of("one", "three"), "/b", FileTypeEnum.FILE))
                .thenReturn(Map.of("three", "条目已移动"));

        var results = service.moveOrCopyBatch(driver, "115", "move", "file", request);

        assertEquals(List.of("one", "", "three"), results.stream().map(BatchOperatorResult::getName).toList());
        assertEquals(List.of(true, false, false), results.stream().map(BatchOperatorResult::isSuccess).toList());
        assertEquals("参数错误", results.get(1).getMessage());
        assertEquals("条目已移动", results.get(2).getMessage());
    }

}