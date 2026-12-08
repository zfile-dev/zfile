package im.zhaojun.zfile.core.util;

import org.springframework.http.MediaType;

public interface DownloadPresentationResolver {

    DownloadPresentation resolveDownloadPresentation(String fileName, boolean forceDownload);

    record DownloadPresentation(MediaType contentType, boolean attachment, String contentSecurityPolicy,
                                boolean noSniff) {
    }

}