package net.ofatech.controlcore.domain.event;

import net.ofatech.controlcore.domain.model.PlayerId;

/** A report was filed. Carries ids only: never the reason, the text or the copied chat lines. */
public record ReportFiled(String id, PlayerId reported) implements DomainEvent {}
