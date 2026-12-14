// SPDX-License-Identifier: LGPL-3.0-or-later
package com.rethinkqaq.flashbackexportextras.integration;

import java.util.function.Consumer;

public interface DownloadTag {
    void flashbackexportextras$onDownload(Consumer<Object> callback);
}
