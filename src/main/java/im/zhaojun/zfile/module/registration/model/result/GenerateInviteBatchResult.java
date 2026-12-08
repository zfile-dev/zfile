package im.zhaojun.zfile.module.registration.model.result;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
public class GenerateInviteBatchResult {

    private Integer batchId;

    private List<String> codes;

}