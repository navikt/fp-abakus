package no.nav.foreldrepenger.abakus.registerdata;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import no.nav.abakus.iaygrunnlag.kodeverk.Fagsystem;
import no.nav.abakus.iaygrunnlag.kodeverk.InntektskildeType;
import no.nav.abakus.iaygrunnlag.kodeverk.YtelseStatus;
import no.nav.foreldrepenger.abakus.felles.jpa.IntervallEntitet;
import no.nav.foreldrepenger.abakus.lonnskomp.domene.LønnskompensasjonRepository;
import no.nav.foreldrepenger.abakus.lonnskomp.domene.LønnskompensasjonVedtak;
import no.nav.foreldrepenger.abakus.registerdata.arbeidsforhold.Arbeidsforhold;
import no.nav.foreldrepenger.abakus.registerdata.arbeidsforhold.ArbeidsforholdIdentifikator;
import no.nav.foreldrepenger.abakus.registerdata.arbeidsforhold.ArbeidsforholdTjeneste;
import no.nav.foreldrepenger.abakus.registerdata.inntekt.komponenten.InntektTjeneste;
import no.nav.foreldrepenger.abakus.registerdata.inntekt.komponenten.InntektsInformasjon;
import no.nav.foreldrepenger.abakus.registerdata.inntekt.komponenten.Inntektstype;
import no.nav.foreldrepenger.abakus.registerdata.inntekt.komponenten.Månedsinntekt;
import no.nav.foreldrepenger.abakus.registerdata.ytelse.arena.FpwsproxyKlient;
import no.nav.foreldrepenger.abakus.registerdata.ytelse.arena.MeldekortUtbetalingsgrunnlagSak;
import no.nav.foreldrepenger.abakus.registerdata.ytelse.dpsak.DpsakKlient;
import no.nav.foreldrepenger.abakus.registerdata.ytelse.dpsak.DpsakVedtak;
import no.nav.foreldrepenger.abakus.registerdata.ytelse.infotrygd.InnhentingInfotrygdTjeneste;
import no.nav.foreldrepenger.abakus.registerdata.ytelse.infotrygd.dto.InfotrygdYtelseGrunnlag;
import no.nav.foreldrepenger.abakus.registerdata.ytelse.kelvin.KelvinKlient;
import no.nav.foreldrepenger.abakus.typer.AktørId;
import no.nav.foreldrepenger.abakus.typer.Beløp;
import no.nav.foreldrepenger.abakus.typer.PersonIdent;
import no.nav.foreldrepenger.abakus.typer.Saksnummer;
import no.nav.foreldrepenger.konfig.Environment;

@ApplicationScoped
public class InnhentingSamletTjeneste {

    private static final Logger LOG = LoggerFactory.getLogger(InnhentingSamletTjeneste.class);
    private static final boolean FAILSOFT_DEV = Environment.current().isDev();
    private ArbeidsforholdTjeneste arbeidsforholdTjeneste;
    private InntektTjeneste inntektTjeneste;
    private FpwsproxyKlient fpwsproxyKlient;
    private InnhentingInfotrygdTjeneste innhentingInfotrygdTjeneste;
    private LønnskompensasjonRepository lønnskompensasjonRepository;
    private KelvinKlient kelvinKlient;
    private DpsakKlient dpsakKlient;

    InnhentingSamletTjeneste() {
        //CDI
    }

    @Inject
    public InnhentingSamletTjeneste(ArbeidsforholdTjeneste arbeidsforholdTjeneste,
                                    InntektTjeneste inntektTjeneste,
                                    InnhentingInfotrygdTjeneste innhentingInfotrygdTjeneste,
                                    LønnskompensasjonRepository lønnskompensasjonRepository,
                                    FpwsproxyKlient fpwsproxyKlient,
                                    KelvinKlient kelvinKlient,
                                    DpsakKlient dpsakKlient) {
        this.arbeidsforholdTjeneste = arbeidsforholdTjeneste;
        this.inntektTjeneste = inntektTjeneste;
        this.fpwsproxyKlient = fpwsproxyKlient;
        this.innhentingInfotrygdTjeneste = innhentingInfotrygdTjeneste;
        this.lønnskompensasjonRepository = lønnskompensasjonRepository;
        this.kelvinKlient = kelvinKlient;
        this.dpsakKlient = dpsakKlient;
    }

    public Map<InntektskildeType, InntektsInformasjon> getInntektsInformasjon(AktørId aktørId, IntervallEntitet periode, Set<InntektskildeType> kilder) {
        return inntektTjeneste.finnInntekt(aktørId.getId(), YearMonth.from(periode.getFomDato()), YearMonth.from(periode.getTomDato()), kilder);
    }

    public List<Månedsinntekt> getLønnskompensasjon(AktørId aktørId, IntervallEntitet periode) {
        List<Månedsinntekt> resultat = new ArrayList<>();
        lønnskompensasjonRepository.hentLønnskompensasjonForIPeriode(aktørId, periode.getFomDato(), periode.getTomDato())
            .stream()
            .filter(lk -> lk.getBeløp().getVerdi().compareTo(BigDecimal.ZERO) > 0)
            .forEach(lk -> resultat.addAll(periodiserLønnskompensasjon(lk)));
        return resultat;
    }

    private List<Månedsinntekt> periodiserLønnskompensasjon(LønnskompensasjonVedtak vedtak) {
        return vedtak.getAnvistePerioder()
            .stream()
            .map(a -> new Månedsinntekt(Inntektstype.LØNN, YearMonth.from(a.getAnvistFom()),
                a.getBeløp().map(Beløp::getVerdi).orElse(BigDecimal.ZERO), null, vedtak.getOrgNummer().getId(), null))
            .filter(mi -> mi.beløp().compareTo(BigDecimal.ZERO) > 0)
            .collect(Collectors.toList());
    }

    public Map<ArbeidsforholdIdentifikator, List<Arbeidsforhold>> getArbeidsforhold(AktørId aktørId,
                                                                                    PersonIdent ident,
                                                                                    IntervallEntitet opplysningsPeriode) {
        return arbeidsforholdTjeneste.finnArbeidsforholdForIdentIPerioden(ident, aktørId, opplysningsPeriode);
    }

    public Map<ArbeidsforholdIdentifikator, List<Arbeidsforhold>> getArbeidsforholdFrilans(AktørId aktørId,
                                                                                           PersonIdent ident,
                                                                                           IntervallEntitet opplysningsPeriode) {
        return arbeidsforholdTjeneste.finnArbeidsforholdFrilansForIdentIPerioden(ident, aktørId, opplysningsPeriode);
    }

    public List<InfotrygdYtelseGrunnlag> innhentInfotrygdGrunnlag(PersonIdent ident, IntervallEntitet periode) {
        if (FAILSOFT_DEV) {
            return innhentingInfotrygdTjeneste.getInfotrygdYtelserFailSoft(ident, periode);
        }
        return innhentingInfotrygdTjeneste.getInfotrygdYtelser(ident, periode);
    }

    public List<InfotrygdYtelseGrunnlag> innhentSpokelseGrunnlag(PersonIdent ident, @SuppressWarnings("unused") IntervallEntitet periode) {
        return innhentingInfotrygdTjeneste.getSPøkelseYtelser(ident, periode.getFomDato());
    }

    public Map<Fagsystem, List<DpsakVedtak>> innhentDagpengerDpsak(PersonIdent ident, IntervallEntitet opplysningsPeriode,
                                                                   Saksnummer saksnummer,
                                                                   List<MeldekortUtbetalingsgrunnlagSak> arena) {
        var antallVedtak = arena.size();
        var antallMeldekort = arena.stream()
            .mapToInt(s -> Optional.ofNullable(s.getMeldekortene()).orElseGet(List::of).size())
            .sum();
        var vedtak = dpsakKlient.hentDagpenger(ident, opplysningsPeriode.getFomDato(), opplysningsPeriode.getTomDato(), saksnummer, antallVedtak, antallMeldekort);
        if (!vedtak.getOrDefault(Fagsystem.DPSAK, List.of()).isEmpty()) {
            LOG.info("DP-DATADELING vedtak {}", vedtak);
        }
        return vedtak;
    }

    public List<MeldekortUtbetalingsgrunnlagSak> innhentMaksimumAAP(PersonIdent ident, IntervallEntitet opplysningsPeriode,
                                                                    Saksnummer saksnummer,
                                                                    List<MeldekortUtbetalingsgrunnlagSak> arena) {
        var fom = opplysningsPeriode.getFomDato();
        var tom = opplysningsPeriode.getTomDato();
        var maksimumRespons = kelvinKlient.hentAAP(ident, fom, tom);
        try {
            sammenligneArenaDirekteVsKelvin(arena, maksimumRespons.get(Fagsystem.ARENA), fom, tom);
        } catch (Exception _) {
            LOG.info("Maksimum AAP sammenligning av Arenadata for sak {} feilet", saksnummer.getVerdi());
        }
        return maksimumRespons.getOrDefault(Fagsystem.KELVIN, List.of());
    }

    private void sammenligneArenaDirekteVsKelvin(List<MeldekortUtbetalingsgrunnlagSak> arena,
                                                 List<MeldekortUtbetalingsgrunnlagSak> kelvin,
                                                 LocalDate opplysingFom, LocalDate opplysingTom) {
        var arenaMK = arena.stream().map(MeldekortUtbetalingsgrunnlagSak::getMeldekortene).flatMap(Collection::stream)
            .filter(m -> !m.getMeldekortFom().isAfter(opplysingTom) && !m.getMeldekortTom().isBefore(opplysingFom))
            .collect(Collectors.toSet());
        var kelvinMK = kelvin.stream().map(MeldekortUtbetalingsgrunnlagSak::getMeldekortene).flatMap(Collection::stream)
            .filter(m -> !m.getMeldekortFom().isAfter(opplysingTom) && !m.getMeldekortTom().isBefore(opplysingFom))
            .collect(Collectors.toSet());
        var vAIkkeK = arena.stream().filter(a -> kelvin.stream().noneMatch(a::likeNokVedtak))
            .map(MeldekortUtbetalingsgrunnlagSak::utskriftUtenMK).collect(Collectors.joining(", "));
        var vKIkkeA = kelvin.stream().filter(a -> arena.stream().noneMatch(a::likeNokVedtak))
            .map(MeldekortUtbetalingsgrunnlagSak::utskriftUtenMK).collect(Collectors.joining(", "));
        var mAIkkeK = arenaMK.stream().filter(a -> kelvinMK.stream().noneMatch(a::equals)).collect(Collectors.toSet());
        var mKIkkeA = kelvinMK.stream().filter(a -> arenaMK.stream().noneMatch(a::equals)).collect(Collectors.toSet());
        if (arena.isEmpty() && kelvin.isEmpty()) {
            return;
        } else if (arenaMK.isEmpty() && kelvinMK.isEmpty()) {
            LOG.info("Maksimum AAP sammenligning begge er uten meldekort");
        } else if (arena.isEmpty() || kelvin.isEmpty()) {
            LOG.info("Maksimum AAP sammenligning fom {} tom {} ene er tom:  arena: {} mk {} kelvin: {} mk {}", opplysingFom, opplysingTom, vAIkkeK, mAIkkeK, vKIkkeA, mKIkkeA);
        } else if (arena.size() != kelvin.size() || arenaMK.size() != kelvinMK.size()) {
            LOG.info("Maksimum AAP sammenligning fom {} tom {} ulik størrelse:  arena: {} mk {} kelvin: {} mk {}", opplysingFom, opplysingTom, vAIkkeK, mAIkkeK, vKIkkeA, mKIkkeA);
        } else {
            var likeNokVedtak = arena.stream().allMatch(a -> kelvin.stream().anyMatch(a::likeNokVedtak));
            var likeMk = kelvinMK.containsAll(arenaMK);
            if (likeNokVedtak && likeMk) {
                LOG.info("Maksimum AAP sammenligning likt svar fra arena og AAP-api vedtak {} mk {}", kelvin.size(), kelvinMK.size());
            } else {
                LOG.info("Maksimum AAP sammenligning fom {} tom {} lik størrelse ulikt innhold: arena: {} mk {} kelvin: {} mk {}", opplysingFom, opplysingTom, vAIkkeK, mAIkkeK, vKIkkeA, mKIkkeA);
            }
        }
    }

    public List<MeldekortUtbetalingsgrunnlagSak> hentDagpengerAAP(PersonIdent ident, IntervallEntitet opplysningsPeriode) {
        var fom = opplysningsPeriode.getFomDato();
        var tom = opplysningsPeriode.getTomDato();
        var saker = fpwsproxyKlient.hentDagpengerAAP(ident, fom, tom);
        return filtrerYtelserTjenester(saker);
    }

    private List<MeldekortUtbetalingsgrunnlagSak> filtrerYtelserTjenester(List<MeldekortUtbetalingsgrunnlagSak> saker) {
        List<MeldekortUtbetalingsgrunnlagSak> filtrert = new ArrayList<>();
        for (MeldekortUtbetalingsgrunnlagSak sak : saker) {
            if (sak.getKravMottattDato() == null) {
                loggArenaIgnorert("kravMottattDato", sak.getSaksnummer(), sak.getMeldekortene().size());
            } else if (YtelseStatus.UNDER_BEHANDLING.equals(sak.getYtelseTilstand()) && sak.getMeldekortene().isEmpty()) {
                loggArenaIgnorert("meldekort", sak.getSaksnummer());
            } else if (sak.getVedtaksPeriodeFom() == null && sak.getMeldekortene().isEmpty()) {
                loggArenaIgnorert("vedtaksDato", sak.getSaksnummer());
            } else if (sak.getVedtaksPeriodeTom() != null && sak.getVedtaksPeriodeTom().isBefore(sak.getVedtaksPeriodeFom()) && sak.getMeldekortene()
                .isEmpty()) {
                loggArenaTomFørFom(sak.getSaksnummer());
            } else {
                filtrert.add(sak);
            }
        }
        return filtrert;
    }

    private void loggArenaIgnorert(String ignorert, Saksnummer saksnummer, int antmeldekort) {
        // Ingen forekomster i loggen, men for sikkerhets skylt
        LOG.info("FP-112843 Ignorerer Arena-sak uten {}, saksnummer: {} antall meldekort {}", ignorert, saksnummer, antmeldekort);
    }


    private void loggArenaIgnorert(String ignorert, Saksnummer saksnummer) {
        LOG.info("FP-112843 Ignorerer Arena-sak uten {}, saksnummer: {}", ignorert, saksnummer);
    }

    private void loggArenaTomFørFom(Saksnummer saksnummer) {
        LOG.info("FP-597341 Ignorerer Arena-sak med vedtakTom før vedtakFom, saksnummer: {}", saksnummer);
    }

}
