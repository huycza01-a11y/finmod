/*
 * KazeXor Patches — Copyright (C) 2026 k4z3x0r (https://github.com/k4z3x0r/kazexor-patches)
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Subject to GPL-3.0 Section 7(b) & 7(c) additional terms in NOTICE:
 * Any redistribution, fork, or derivative work MUST preserve this notice
 * and visibly credit https://github.com/k4z3x0r/kazexor-patches.
 */
package app.zaxor.patches.zalo

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val CHAT_ROW_HAS_CAPTION = "Lcom/zing/zalo/ui/chat/chatrow/ChatRowHasCaption;"

private object ChatRowHasCaptionDrawFingerprint : Fingerprint(
    definingClass = CHAT_ROW_HAS_CAPTION,
    returnType = "V",
    accessFlags = listOf(AccessFlags.PUBLIC),
    parameters = listOf("Landroid/graphics/Canvas;"),
    filters = listOf(
        methodCall(
            definingClass = "Landroid/text/Layout;",
            name = "draw",
            parameters = listOf("Landroid/graphics/Canvas;"),
        ),
    ),
)

@Suppress("unused")
val customChatTextColorPatch = patch(
    name = "Custom chat text color",
    description = "Live 5-target color studio in Zaxor Settings to customize outgoing/incoming text, links, and chat bubble background colors without restarting.",
    default = true,
) {
    compatibleWith(ZALO_COMPATIBILITY)

    dependsOn(nativeSignaturePatch)
    extendWith(ZALO_EXTENSION_FILE)

    execute {
        registerApplied(PatchId.CUSTOM_CHAT_TEXT_COLOR)
        check(ChatRowHasCaptionDrawFingerprint.matchAll(1..1).size == 1)

        val drawMethod = ChatRowHasCaptionDrawFingerprint.method
        val drawImpl = drawMethod.implementation!!
        val drawInsns = drawImpl.instructions.toList()

        val drawIdx = drawInsns.indices.single { idx ->
            val ins = drawInsns[idx]
            val ref = (ins as? ReferenceInstruction)?.reference as? MethodReference
            ins.opcode == Opcode.INVOKE_VIRTUAL &&
                ref != null &&
                ref.definingClass == "Landroid/text/Layout;" &&
                ref.name == "draw" &&
                ref.parameterTypes.map { it.toString() } == listOf("Landroid/graphics/Canvas;")
        }
        val drawCall = drawInsns[drawIdx] as FiveRegisterInstruction
        val thisReg = drawImpl.registerCount - 2
        val layoutReg = drawCall.registerC
        val canvasReg = drawCall.registerD
        check(thisReg in 0..15 && layoutReg in 0..15 && canvasReg in 0..15) {
            "Unexpected registers in ChatRowHasCaption draw: this=v$thisReg layout=v$layoutReg canvas=v$canvasReg"
        }

        // Dynamically locate the recalled/dimmed boolean field read right before Layout.draw(Canvas).
        val dimmedFieldName = (drawIdx - 1 downTo 0).asSequence()
            .filter { drawInsns[it].opcode == Opcode.IGET_BOOLEAN }
            .mapNotNull { (drawInsns[it] as? ReferenceInstruction)?.reference as? FieldReference }
            .first { it.definingClass == CHAT_ROW_HAS_CAPTION && it.type == "Z" }
            .name

        bakeStringStub(CHAT_TEXT_COLOR, "bakedDimmedField", dimmedFieldName)

        // Replace Layout.draw(Canvas) in-place so goto targets & try/catch stay intact.
        drawMethod.replaceInstruction(
            drawIdx,
            "invoke-static {v$thisReg, v$layoutReg, v$canvasReg}, $CHAT_TEXT_COLOR->drawLayout(Landroid/view/View;Landroid/text/Layout;Landroid/graphics/Canvas;)V",
        )

        val bubbleMethod = ZaloChatBubbleDrawAnchor.installOnce()
        registerHooks(PatchId.CUSTOM_CHAT_TEXT_COLOR, drawMethod, bubbleMethod)
        attachZaxorSettings("attachCustomChatTextColor")
    }
}
