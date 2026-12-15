package io.github.qazcto7.velonet.mixin.shared.network.pipeline.encryption;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import java.nio.ByteBuffer;
import javax.crypto.Cipher;
import javax.crypto.ShortBufferException;
import net.minecraft.network.CipherBase;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Eliminates vanilla {@link CipherBase}'s permanently retained high-watermark {@code byte[]} arrays
 * and redundant heap copies by encrypting/decrypting directly via {@link Cipher#update(ByteBuffer, ByteBuffer)}
 * on direct Netty {@link ByteBuf}s, while preserving Minecraft 26.4's exact {@code SessionKeys}/{@code IVPair}
 * {@link Cipher} instances (and full ViaFabricPlus &amp; e4mc compatibility).
 */
@Mixin(CipherBase.class)
public class CipherBaseMixin {
    @Shadow
    @Final
    private Cipher cipher;

    @Inject(method = "decipher", at = @At("HEAD"), cancellable = true)
    private void velonet$decipher(ChannelHandlerContext ctx, ByteBuf in, CallbackInfoReturnable<ByteBuf> cir)
            throws ShortBufferException {
        int readable = in.readableBytes();
        if (readable == 0) {
            cir.setReturnValue(Unpooled.EMPTY_BUFFER);
            return;
        }

        int outSize = this.cipher.getOutputSize(readable);
        ByteBuf out = ctx.alloc().directBuffer(outSize);
        boolean success = false;
        try {
            velonet$updateIntoContiguous(in, readable, out, outSize);
            success = true;
            cir.setReturnValue(out);
        } finally {
            if (!success) {
                out.release();
            }
        }
    }

    @Inject(method = "encipher", at = @At("HEAD"), cancellable = true)
    private void velonet$encipher(ByteBuf in, ByteBuf out, CallbackInfo ci) throws ShortBufferException {
        ci.cancel();
        int readable = in.readableBytes();
        if (readable == 0) {
            return;
        }

        int outSize = this.cipher.getOutputSize(readable);
        out.ensureWritable(outSize);
        if (out.nioBufferCount() == 1) {
            velonet$updateIntoContiguous(in, readable, out, outSize);
            return;
        }

        ByteBuf tempOut = out.alloc().directBuffer(outSize);
        try {
            velonet$updateIntoContiguous(in, readable, tempOut, outSize);
            out.writeBytes(tempOut);
        } finally {
            tempOut.release();
        }
    }

    @Unique
    private void velonet$updateIntoContiguous(ByteBuf in, int readable, ByteBuf out, int outSize)
            throws ShortBufferException {
        int outWriterIndex = out.writerIndex();
        ByteBuffer outNio = out.nioBuffer(outWriterIndex, outSize);
        int written = 0;

        int inNioCount = in.nioBufferCount();
        if (inNioCount == 1) {
            ByteBuffer inNio = in.nioBuffer(in.readerIndex(), readable);
            written = this.cipher.update(inNio, outNio);
        } else if (inNioCount > 1) {
            for (ByteBuffer slice : in.nioBuffers(in.readerIndex(), readable)) {
                if (slice.hasRemaining()) {
                    written += this.cipher.update(slice, outNio);
                }
            }
        } else {
            ByteBuf tempIn = out.alloc().directBuffer(readable);
            try {
                tempIn.writeBytes(in, in.readerIndex(), readable);
                written = this.cipher.update(tempIn.nioBuffer(0, readable), outNio);
            } finally {
                tempIn.release();
            }
        }

        in.skipBytes(readable);
        out.writerIndex(outWriterIndex + written);
    }
}
