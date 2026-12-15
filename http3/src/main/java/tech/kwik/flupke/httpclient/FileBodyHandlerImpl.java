package tech.kwik.flupke.httpclient;

import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.List;
import java9.util.concurrent.CompletableFuture;
import java9.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;


public class FileBodyHandlerImpl implements HttpResponse.BodyHandler<Path> {

    private final Path file;

    public FileBodyHandlerImpl(Path file) {
        this.file = file;
    }

    @Override
    public HttpResponse.BodySubscriber<Path> apply(HttpResponse.ResponseInfo responseInfo)
    {
        return new HttpResponse.BodySubscriber<Path>() {
            private FileOutputStream outputStream;
            private Flow.Subscription subscription;
            private final CompletableFuture<Path> future = new CompletableFuture<>();

            @Override
            public void onSubscribe(Flow.Subscription subscription) {
                this.subscription = subscription;
                try {
                    outputStream = new FileOutputStream(file.toFile());
                } catch (FileNotFoundException e) {
                    future.completeExceptionally(e);
                    subscription.cancel();
                    return;
                }
                subscription.request(Long.MAX_VALUE);
            }

            @Override
            public void onNext(List<ByteBuffer> buffers) {
                if (future.isDone()) return;
                try {
                    for (ByteBuffer buffer : buffers) {
                        while (buffer.hasRemaining()) outputStream.getChannel().write(buffer);
                    }
                } catch (IOException e) {
                    onError(e);
                    subscription.cancel();
                }
            }

            @Override
            public void onError(Throwable throwable) {
                if (future.isDone()) return;
                try {
                    outputStream.close();
                } catch (IOException closeError) {
                    throwable.addSuppressed(closeError);
                }
                future.completeExceptionally(throwable);
            }

            @Override
            public void onComplete() {
                if (future.isDone()) return;
                try {
                    outputStream.close();
                    future.complete(file);
                } catch (IOException e) {
                    future.completeExceptionally(e);
                }
            }

            @Override
            public CompletionStage<Path> getBody() {
                return future;
            }
        };
    }
}
