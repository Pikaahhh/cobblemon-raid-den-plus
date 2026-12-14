{
    name: 'raiddenplussvshield',
    effectType: 'Condition',
    onTryHit(target, source, move) {
        if (target === source || move.category !== 'Status') return;
        this.add('-immune', target);
        return null;
    },
    onSourceModifyDamage(damage, source, target, move) {
        if (!source.terastallized) return this.chainModify(0.2);
        return this.chainModify(move.type === source.terastallized ? 0.75 : 0.35);
    }
}
