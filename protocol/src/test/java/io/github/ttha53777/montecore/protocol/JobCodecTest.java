package io.github.ttha53777.montecore.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.protobuf.InvalidProtocolBufferException;
import io.github.ttha53777.montecore.engine.GoldenJob;
import io.github.ttha53777.montecore.engine.portfolio.LinearPosition;
import io.github.ttha53777.montecore.engine.portfolio.Market;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.portfolio.PricingSettings;
import io.github.ttha53777.montecore.engine.portfolio.Underlying;
import io.github.ttha53777.montecore.engine.portfolio.WorstOfOption;
import io.github.ttha53777.montecore.engine.pricing.OptionType;
import io.github.ttha53777.montecore.engine.simulation.GbmModel;
import io.github.ttha53777.montecore.engine.simulation.LocalRunner;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import io.github.ttha53777.montecore.engine.simulation.SimulationResult;
import io.github.ttha53777.montecore.protocol.message.JobMessage;
import io.github.ttha53777.montecore.protocol.message.PositionMessage;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class JobCodecTest {

  @ParameterizedTest
  @EnumSource
  void convertedJobsGiveTheGoldenResult(GoldenJob golden) throws Exception {
    SimulationResult result = LocalRunner.run(sendAndReceive(golden.job()), 2);

    assertEquals(golden.risk(), result.risk());
    assertEquals(golden.contributions(), result.contributions(2));
  }

  /** Covers what the golden results do not depend on, and values that use all 64 bits. */
  @Test
  void keepsEveryInput() throws Exception {
    WorstOfOption call =
        new WorstOfOption(
            "CALL",
            OptionType.CALL,
            7,
            1.1,
            2,
            List.of(new Underlying("B", 3, 0.4), new Underlying("A", 5, 0.6)),
            new double[][] {{1, -0.25}, {-0.25, 1}});
    PricingSettings settings = new PricingSettings(10, Long.MAX_VALUE);
    Market market = new Market(Map.of("A", 11.0, "B", 13.0, "UNUSED", 17.0), -0.01);
    Portfolio portfolio =
        new Portfolio(
            List.of(new LinearPosition("HOLDING", "A", Double.MIN_VALUE), call), market, settings);
    GbmModel model =
        new GbmModel(
            List.of("A", "B"),
            new double[] {-0.0, 0.1},
            new double[] {0.2, 0.3},
            new double[][] {{1, 0.5}, {0.5, 1}});
    long paths = 5_000_000_000L;
    SimulationJob job =
        new SimulationJob(model, portfolio, 0.5, 0.95, Long.MIN_VALUE, paths, 123_456_789);

    SimulationJob received = sendAndReceive(job);

    assertEquals(0.5, received.horizonYears());
    assertEquals(0.95, received.confidence());
    assertEquals(Long.MIN_VALUE, received.seed());
    assertEquals(paths, received.pathCount());
    assertEquals(123_456_789, received.blockSize());
    assertEquals(List.of("A", "B"), received.model().assets());
    assertEquals(-0.0, received.model().drift(0));
    assertEquals(0.1, received.model().drift(1));
    assertEquals(0.2, received.model().volatility(0));
    assertEquals(0.5, received.model().correlation(0, 1));
    assertEquals(market, received.portfolio().market());
    assertEquals(Optional.of(settings), received.portfolio().pricingSettings());
    assertEquals(portfolio.positions().get(0), received.portfolio().positions().get(0));
    WorstOfOption option = (WorstOfOption) received.portfolio().positions().get(1);
    assertEquals("CALL", option.name());
    assertEquals(OptionType.CALL, option.type());
    assertEquals(7, option.notional());
    assertEquals(1.1, option.strike());
    assertEquals(2, option.yearsToExpiry());
    assertEquals(call.underlyings(), option.underlyings());
    assertEquals(-0.25, option.correlation(0, 1));
  }

  @Test
  void keepsAbsentPricingSettingsAbsent() throws Exception {
    SimulationJob received = sendAndReceive(GoldenJob.LINEAR.job());

    assertEquals(Optional.empty(), received.portfolio().pricingSettings());
  }

  @Test
  void rejectsAnEmptyMessage() {
    assertInvalid(JobMessage.getDefaultInstance());
  }

  @Test
  void rejectsAMissingCorrelation() {
    JobMessage.Builder message = JobCodec.encode(GoldenJob.LINEAR.job()).toBuilder();
    List<Double> correlations = message.getModel().getCorrelationsList();
    message
        .getModelBuilder()
        .clearCorrelations()
        .addAllCorrelations(correlations.subList(1, correlations.size()));

    assertInvalid(message.build());
  }

  @Test
  void rejectsAPositionOfUnknownKind() {
    JobMessage.Builder message = JobCodec.encode(GoldenJob.LINEAR.job()).toBuilder();
    message.getPortfolioBuilder().setPositions(0, PositionMessage.newBuilder().setName("A0"));

    assertInvalid(message.build());
  }

  @Test
  void rejectsAnUnknownOptionType() {
    JobMessage.Builder message = JobCodec.encode(GoldenJob.EUROPEAN_OPTIONS.job()).toBuilder();
    message.getPortfolioBuilder().getPositionsBuilder(5).getEuropeanBuilder().setTypeValue(9);

    assertInvalid(message.build());
  }

  private static void assertInvalid(JobMessage message) {
    assertThrows(IllegalArgumentException.class, () -> JobCodec.decode(message));
  }

  /** Goes through bytes, as a job sent to another machine does. */
  private static SimulationJob sendAndReceive(SimulationJob job)
      throws InvalidProtocolBufferException {
    return JobCodec.decode(JobMessage.parseFrom(JobCodec.encode(job).toByteArray()));
  }
}
