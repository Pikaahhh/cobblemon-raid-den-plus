{
    name: 'raiddenpluscheercrit',
    effectType: 'Condition',
    onStart() {
        this.effectState.layers = 1;
    },
    onRestart() {
        if (this.effectState.layers >= 3) return false;
        this.effectState.layers++;
    },
    onModifyCritRatio(critRatio) {
        return critRatio + this.effectState.layers;
    }
}
