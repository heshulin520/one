package dev.instrument.osncollector;

import java.io.File;

public final class CollectionResult {
    public final File directory;
    public final File zipFile;
    public final int packageCount;
    public final int systemPackageCount;
    public final int userPackageCount;
    public final int readableApkCount;
    public final int copiedApkCount;
    public final int failedApkCount;
    public final long readableApkBytes;
    public final int systemDumpCommandCount;
    public final int systemFileCount;
    public final int copiedSystemAssetCount;
    public final int updateCandidateCount;
    public final int copiedUpdatePackageCount;
    public final long copiedUpdatePackageBytes;

    CollectionResult(File directory, File zipFile, int packageCount, int systemPackageCount,
            int userPackageCount, int readableApkCount, int copiedApkCount, int failedApkCount,
            long readableApkBytes, int systemDumpCommandCount, int systemFileCount,
            int copiedSystemAssetCount, int updateCandidateCount,
            int copiedUpdatePackageCount, long copiedUpdatePackageBytes) {
        this.directory = directory;
        this.zipFile = zipFile;
        this.packageCount = packageCount;
        this.systemPackageCount = systemPackageCount;
        this.userPackageCount = userPackageCount;
        this.readableApkCount = readableApkCount;
        this.copiedApkCount = copiedApkCount;
        this.failedApkCount = failedApkCount;
        this.readableApkBytes = readableApkBytes;
        this.systemDumpCommandCount = systemDumpCommandCount;
        this.systemFileCount = systemFileCount;
        this.copiedSystemAssetCount = copiedSystemAssetCount;
        this.updateCandidateCount = updateCandidateCount;
        this.copiedUpdatePackageCount = copiedUpdatePackageCount;
        this.copiedUpdatePackageBytes = copiedUpdatePackageBytes;
    }
}
