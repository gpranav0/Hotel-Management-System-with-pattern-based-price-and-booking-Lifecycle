package org.waypoint;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Clock;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.WRITE;

final class HotelStore implements AutoCloseable {
    private final Path file;
    private final FileChannel lockChannel;

    HotelStore(Path path) throws IOException {
        file = path.toAbsolutePath().normalize();
        Files.createDirectories(file.getParent());
        lockChannel = FileChannel.open(file.resolveSibling(file.getFileName() + ".lock"), CREATE, WRITE);
        try {
            if (lockChannel.tryLock() == null) {
                throw new IOException("Another session is using this data file.");
            }
        } catch (IOException | OverlappingFileLockException failure) {
            try {
                lockChannel.close();
            } catch (IOException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            if (failure instanceof IOException ioFailure) {
                throw ioFailure;
            }
            throw new IOException("Another session is using this data file.", failure);
        }
    }

    Hotel load(Clock clock) throws IOException {
        try (var input = Files.newInputStream(file)) {
            return HotelSnapshot.read(input, clock);
        } catch (NoSuchFileException e) {
            return new Hotel(clock);
        } catch (IOException | RuntimeException e) {
            throw new IOException("Could not load hotel data from " + file + ". " + e.getMessage(), e);
        }
    }

    void save(Hotel hotel) throws IOException {
        Path temporary = Files.createTempFile(file.getParent(), ".hotel-", ".tmp");
        try {
            try (var output = Files.newOutputStream(temporary)) {
                HotelSnapshot.write(hotel, output);
            }
            try (FileChannel channel = FileChannel.open(temporary, WRITE)) {
                channel.force(true);
            }
            Files.move(temporary, file, ATOMIC_MOVE, REPLACE_EXISTING);
        } catch (IOException failure) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    @Override
    public void close() throws IOException {
        lockChannel.close();
    }
}
