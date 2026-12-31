package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.pokemon.feature.*;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Species;
import com.github.yajatkaul.mega_showdown.gimmick.MegaGimmick;
import net.minecraft.core.Registry;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class MegaForms {
    private MegaForms() {}

    private static List<MegaGimmick> getMegas(Species species, @Nullable Registry<MegaGimmick> megas) {
        if (megas == null) return List.of();
        return megas.stream().filter(mega -> mega.pokemons().contains(species.getName())).toList();
    }

    public static @Nullable String getMegaAspect(Species species, @Nullable Registry<MegaGimmick> megas) {
        String best = null;
        for (MegaGimmick mega : getMegas(species, megas)) {
            for (String aspect : mega.aspect_conditions().aspectApply().aspects()) {
                if (aspect.equals("mega_evolution=mega")) return aspect;
                if (best == null || best.endsWith("_z") && !aspect.endsWith("_z")) best = aspect;
            }
        }
        return best;
    }

    public static String getBaseForm(Species species, String aspect, @Nullable Registry<MegaGimmick> megas) {
        String first = null;
        for (MegaGimmick mega : getMegas(species, megas)) {
            if (!mega.aspect_conditions().aspectApply().aspects().contains(aspect)) continue;
            String required = getRequiredProperties(species, mega);
            if ("".equals(required)) return "";
            if (first == null) first = required;
        }
        if (first == null) return "";
        return first;
    }

    public static @Nullable String getRequiredProperties(Species species, MegaGimmick mega) {
        var apply = mega.aspect_conditions().aspectApply();
        List<List<String>> aspects = apply.aspect().required_aspects();
        List<String> requiredAspects = new ArrayList<>(aspects.isEmpty() ? List.of() : aspects.getFirst());
        List<String> forms = apply.form().required_forms();
        for (FormData form : forms.isEmpty() ? List.<FormData>of() : species.getForms()) {
            if (form.getName().equalsIgnoreCase(forms.getFirst())) requiredAspects.addAll(form.getAspects());
        }
        StringBuilder properties = new StringBuilder();
        for (String need : requiredAspects) {
            String property = findProperty(species, need);
            if (property == null) return null;
            if (properties.indexOf(property) < 0) properties.append(' ').append(property);
        }
        return properties.toString();
    }

    private static @Nullable String findProperty(Species species, String aspect) {
        for (SpeciesFeatureProvider<?> feature : SpeciesFeatures.INSTANCE.getFeaturesFor(species)) {
            if (feature instanceof FlagSpeciesFeatureProvider flag && flag.isAspect() && flag.getKeys().contains(aspect)) {
                return aspect + "=true";
            }
            if (!(feature instanceof ChoiceSpeciesFeatureProvider choices)) continue;
            for (String choiceValue : choices.getChoices()) {
                if (choices.getAspectFormat().replace("{{choice}}", choiceValue).equals(aspect)) {
                    return choices.getKeys().getFirst() + "=" + choiceValue;
                }
            }
        }
        return null;
    }
}
