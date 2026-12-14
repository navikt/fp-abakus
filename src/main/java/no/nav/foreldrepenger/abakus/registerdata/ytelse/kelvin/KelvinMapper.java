package no.nav.foreldrepenger.abakus.registerdata.ytelse.kelvin;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import no.nav.abakus.iaygrunnlag.kodeverk.Fagsystem;
import no.nav.abakus.iaygrunnlag.kodeverk.YtelseType;
import no.nav.foreldrepenger.abakus.registerdata.ytelse.arena.MeldekortUtbetalingsgrunnlagMeldekort;
import no.nav.foreldrepenger.abakus.registerdata.ytelse.arena.MeldekortUtbetalingsgrunnlagSak;
import no.nav.foreldrepenger.abakus.typer.Saksnummer;
import no.nav.foreldrepenger.konfig.Environment;
import no.nav.fpsak.tidsserie.LocalDateInterval;
import no.nav.fpsak.tidsserie.LocalDateSegment;
import no.nav.fpsak.tidsserie.LocalDateTimeline;
import no.nav.vedtak.konfig.Tid;

public class KelvinMapper {
    private static final Logger LOG = LoggerFactory.getLogger(KelvinMapper.class);
    private static final Environment ENV = Environment.current();

    private KelvinMapper() {
    }

    static List<MeldekortUtbetalingsgrunnlagSak> mapTilMeldekortAclKelvin(List<ArbeidsavklaringspengerResponse.AAPVedtak> vedtak) {
        return vedtak.stream()
            .map(KelvinMapper::mapTilMeldekortSakAclKelvin)
            .sorted(Comparator.comparing(MeldekortUtbetalingsgrunnlagSak::getVedtaksPeriodeFom))
            .toList();
    }

    private static MeldekortUtbetalingsgrunnlagSak mapTilMeldekortSakAclKelvin(ArbeidsavklaringspengerResponse.AAPVedtak vedtak) {
        var aktuellDagsats = Optional.ofNullable(vedtak.dagsatsEtterUføreReduksjon()).orElseGet(vedtak::dagsats);
        var aktuellDagsatsMedBarnetillegg = aktuellDagsats + Optional.ofNullable(vedtak.barnetillegg()).orElse(0);
        var mappedUtbetaling = mapKelvinUtbetalinger(vedtak.utbetaling());
        var mk = mappedUtbetaling.stream()
            .map(u -> KelvinMapper.mapTilMeldekortMKAclKelvin(u, aktuellDagsats, vedtak.dagsats(), aktuellDagsatsMedBarnetillegg))
            .sorted(Comparator.comparing(MeldekortUtbetalingsgrunnlagMeldekort::getMeldekortFom))
            .toList();
        return MeldekortUtbetalingsgrunnlagSak.MeldekortSakBuilder.ny()
            .leggTilMeldekort(mk)
            .medType(YtelseType.ARBEIDSAVKLARINGSPENGER)
            .medTilstand(KelvinKlient.tilTilstand(vedtak.status()))
            .medKilde(Fagsystem.KELVIN)
            .medSaksnummer(Optional.ofNullable(vedtak.saksnummer()).map(Saksnummer::new).orElse(null))
            .medKravMottattDato(vedtak.vedtaksdato())
            .medVedtattDato(vedtak.vedtaksdato())
            .medVedtaksPeriodeFom(Tid.fomEllerMin(vedtak.periode().fraOgMedDato()))
            .medVedtaksPeriodeTom(Tid.tomEllerMax(vedtak.periode().tilOgMedDato()))
            .medVedtaksDagsats(BigDecimal.valueOf(aktuellDagsatsMedBarnetillegg))
            .build();
    }

    private static MeldekortUtbetalingsgrunnlagMeldekort mapTilMeldekortMKAclKelvin(LocalDateSegment<MappedUtbetaling> utbetaling,
                                                                                    Integer aktuellDagsats, Integer vedtakDagsats,
                                                                                    Integer nettoDagsatsMedTillegg) {
        var utbetalingsgradFraUtbetaling = Optional.ofNullable(utbetaling.getValue().utbetalingProsent()).map(BigDecimal::valueOf).orElse(BigDecimal.ZERO);
        var brukUtbetalingsgrad = justertUtbetalingsgrad(utbetalingsgradFraUtbetaling, aktuellDagsats, vedtakDagsats);
        // Bruker denne fordi utbetaling.dagsats (og barnetillegg) er ferdig redusert med utbetalingsgrad fra kilden
        var dagsats = Optional.ofNullable(nettoDagsatsMedTillegg).map(BigDecimal::valueOf).orElse(BigDecimal.ZERO);
        return MeldekortUtbetalingsgrunnlagMeldekort.MeldekortMeldekortBuilder.ny()
            .medMeldekortFom(Tid.fomEllerMin(utbetaling.getLocalDateInterval().getFomDato()))
            .medMeldekortTom(Tid.tomEllerMax(utbetaling.getLocalDateInterval().getTomDato()))
            .medBeløp(Optional.ofNullable(utbetaling.getValue().sumUtbetalt()).map(BigDecimal::valueOf).orElse(BigDecimal.ZERO))
            .medDagsats(dagsats)
            .medUtbetalingsgrad(brukUtbetalingsgrad)
            .build();
    }

    private static BigDecimal justertUtbetalingsgrad(BigDecimal utbetalingsgrad, Integer aktuellDagsats, Integer vedtakDagsats) {
        if (Objects.equals(aktuellDagsats, vedtakDagsats)) {
            return utbetalingsgrad;
        } else {
            if (!ENV.isLocal())
                LOG.warn("Merk Dem! Kelvin-tilfelle med uføresamordning. Si fra i daglig overvåkning for nærmere analyse");
            // Her vil tilfelle med uførereduksjon ha en ubetalingsgrad mellom 0 og 100 gitt av uførereduksjonen + aktivitet i perioden
            // Gjør derfor en normalisering slik at bruker med 60% AAP får utbetalingsgrad 100% ved full AAP-utbetaling uten aktivitet
            var beregnetUtbetalingsgrad = utbetalingsgrad
                .multiply(BigDecimal.valueOf(vedtakDagsats)).divide(BigDecimal.valueOf(aktuellDagsats), 0, RoundingMode.HALF_EVEN);
            LOG.info("Kelvin-saker Kelvin UFO beregnet utbetgrad: Utbetalingsgrad {} beregnet {} redusertvedtaksats {} vedtaksats {}",
                utbetalingsgrad, beregnetUtbetalingsgrad, aktuellDagsats, vedtakDagsats);
            return beregnetUtbetalingsgrad;
        }
    }

    private record MappedUtbetaling(Integer utbetalingProsent, Integer utbetaltForDag, Integer sumUtbetalt) implements Comparable<MappedUtbetaling> {

        MappedUtbetaling(ArbeidsavklaringspengerResponse.AAPUtbetaling utbetaling) {
            this(utbetaling.utbetalingsgrad(), utbetaling.dagsats() + utbetaling.barnetillegg(), utbetaling.belop());
        }

        @Override
        public int compareTo(MappedUtbetaling o) {
            var utbetaltDiff = Integer.compare(this.utbetaltForDag, o.utbetaltForDag);
            return utbetaltDiff == 0 ? Integer.compare(this.utbetalingProsent, o.utbetalingProsent) : utbetaltDiff;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            return o instanceof MappedUtbetaling that && utbetalingProsent.equals(that.utbetalingProsent) && utbetaltForDag.equals(that.utbetaltForDag);
        }

        @Override
        public int hashCode() {
            return Objects.hash(utbetalingProsent, utbetaltForDag);
        }
    }

    private static LocalDateTimeline<MappedUtbetaling> mapKelvinUtbetalinger(List<ArbeidsavklaringspengerResponse.AAPUtbetaling> utbetalinger) {
        var mapped = utbetalinger.stream()
            .map(u -> new LocalDateSegment<>(u.periode().fraOgMedDato(), u.periode().tilOgMedDato(), new MappedUtbetaling(u)))
            .collect(Collectors.collectingAndThen(Collectors.toList(), LocalDateTimeline::new));
        // Slå sammen dager med lik sats og utbetalingsgrad og strekk over helg. Summer sumUtbetalt ved sammenslåing
        var netto = mapped.compress(LocalDateInterval::abutsWorkdays, MappedUtbetaling::equals, KelvinMapper::slåSammenNaboer);
        // Utvider perioder som slutter på fredag til søndag pga konvensjon fra Kelvin (typisk mandag til neste uke fredag) vs Arena (alltid mandag til neste uke søndag)
        return weekendExtension(netto);
    }

    private static LocalDateSegment<MappedUtbetaling> slåSammenNaboer(LocalDateInterval i,
                                                                            LocalDateSegment<MappedUtbetaling> lhs,
                                                                            LocalDateSegment<MappedUtbetaling> rhs) {
        return new LocalDateSegment<>(i, new MappedUtbetaling(lhs.getValue().utbetalingProsent(), lhs.getValue().utbetaltForDag(),
            lhs.getValue().sumUtbetalt() + rhs.getValue().sumUtbetalt()));
    }
    private static LocalDateTimeline<MappedUtbetaling> weekendExtension(LocalDateTimeline<MappedUtbetaling> timeline) {
        var segmenter = List.copyOf(timeline.segmenter());
        var nyeSegment = IntStream.range(0, segmenter.size())
            .mapToObj(i -> utvidFredagTilSøndag(segmenter.get(i), i + 1 < segmenter.size() ? segmenter.get(i + 1) : null))
            .toList();
        return new LocalDateTimeline<>(nyeSegment);
    }

    private static LocalDateSegment<MappedUtbetaling> utvidFredagTilSøndag(LocalDateSegment<MappedUtbetaling> current,
                                                                           LocalDateSegment<MappedUtbetaling> next) {
        if (current.getTom().getDayOfWeek() == DayOfWeek.FRIDAY && current.getTom().isBefore(Tid.TIDENES_ENDE)) {
            var søndag = current.getTom().plusDays(2);
            if (next == null || next.getFom().isAfter(søndag)) {
                return new LocalDateSegment<>(current.getFom(), søndag, current.getValue());
            }
        }
        return current;
    }
}
