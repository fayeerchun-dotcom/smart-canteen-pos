package com.canteen.pos.common;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * 打烊备份（SRS DR-11）：退出时把 pos.db 复制成 backup/pos_yyyyMMdd.db，只留最近 7 份。
 * 备份失败只打 WARN，绝不因为备份没成就关不掉程序。
 */
public final class BackupService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final int KEEP = 7;

    private BackupService() {
    }

    public static void backup(String dbPath, String backupDir) {
        Path source = Path.of(dbPath);
        if (!Files.exists(source)) {
            return;
        }
        Path dir = Path.of(backupDir);
        try {
            Files.createDirectories(dir);
            Path target = dir.resolve("pos_" + LocalDate.now().format(DAY) + ".db");
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
            prune(dir);
            System.out.println("已备份数据库：" + target.toAbsolutePath().normalize());
        } catch (IOException e) {
            System.out.println("[WARN] 备份失败（不影响退出）：" + e.getMessage());
        }
    }

    private static void prune(Path dir) throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            List<Path> backups = files
                    .filter(p -> p.getFileName().toString().matches("pos_\\d{8}\\.db"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
            for (int i = 0; i < backups.size() - KEEP; i++) {
                Files.deleteIfExists(backups.get(i));
            }
        }
    }
}
