package ch.obya.pta.shopping.infrastructure.web;

import java.util.Map;
import java.util.Set;

import ch.obya.pta.common.domain.vo.Name;
import ch.obya.pta.common.domain.vo.Quota;
import ch.obya.pta.common.domain.vo.Text;
import ch.obya.pta.common.domain.vo.Validity;
import ch.obya.pta.shopping.domain.aggregate.Article;
import ch.obya.pta.shopping.domain.vo.ArticleId;
import ch.obya.pta.shopping.domain.vo.CourseDetails;
import ch.obya.pta.shopping.domain.vo.Price;
import ch.obya.pta.shopping.domain.vo.Tag;
import ch.obya.pta.shopping.domain.vo.Translation;

@lombok.Builder(builderClassName = "Builder", toBuilder = true)
public record ArticleDto(
        ArticleId id,
        Name name,
        Text description,
        Validity validity,
        Price price,
        Set<Tag> profile,
        Set<Tag> grants,
        Quota quota,
        CourseDetails course,
        ch.obya.pta.shopping.domain.vo.AppointmentDetails appointment,
        /* the programme template sold, for a PROGRAM article */
        java.util.UUID program,
        /* for a PRODUCT article: none is left for now; absent from a change: kept */
        Boolean soldOut,
        /* the pack of exercises sold (pta-training's), for an EXERCISES article */
        java.util.UUID pack,
        /* what a DIGITAL article gives access to: files and links; read only, changed by /articles/{id}/contents */
        java.util.List<ch.obya.pta.shopping.domain.vo.Content> contents,
        /* to whom a product, digital product or pack is offered; absent from a change: kept */
        ch.obya.pta.shopping.domain.vo.Market market,
        /* the words translated, by language; absent from a change: kept */
        Map<String, Translation> translations
) {
    public static ArticleDto from(Article article) {
        var state = article.state();
        return ArticleDto.builder()
                .id(article.id())
                .name(state.name())
                .description(state.description())
                .validity(state.validity())
                .price(state.price())
                .profile(state.profile())
                .grants(state.grants())
                .quota(state.quota())
                .course(state.course())
                .appointment(state.appointment())
                .program(state.program())
                .soldOut(state.soldOut())
                .pack(state.pack())
                .contents(state.contents().isEmpty() ? null : state.contents())
                .market(state.market())
                .translations(state.translations())
                .build();
    }
}
