package io.github.ttha53777.montecore.protocol;

import io.github.ttha53777.montecore.engine.portfolio.EuropeanOption;
import io.github.ttha53777.montecore.engine.portfolio.LinearPosition;
import io.github.ttha53777.montecore.engine.portfolio.Market;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.portfolio.Position;
import io.github.ttha53777.montecore.engine.portfolio.PricingSettings;
import io.github.ttha53777.montecore.engine.portfolio.Underlying;
import io.github.ttha53777.montecore.engine.portfolio.WorstOfOption;
import io.github.ttha53777.montecore.engine.pricing.OptionType;
import io.github.ttha53777.montecore.engine.simulation.GbmModel;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import io.github.ttha53777.montecore.protocol.message.EuropeanOptionMessage;
import io.github.ttha53777.montecore.protocol.message.JobMessage;
import io.github.ttha53777.montecore.protocol.message.LinearPositionMessage;
import io.github.ttha53777.montecore.protocol.message.ModelMessage;
import io.github.ttha53777.montecore.protocol.message.OptionTypeMessage;
import io.github.ttha53777.montecore.protocol.message.PortfolioMessage;
import io.github.ttha53777.montecore.protocol.message.PositionMessage;
import io.github.ttha53777.montecore.protocol.message.PricingSettingsMessage;
import io.github.ttha53777.montecore.protocol.message.UnderlyingMessage;
import io.github.ttha53777.montecore.protocol.message.WorstOfOptionMessage;
import java.util.List;

/**
 * Converts jobs to and from messages. A converted job gives bit-identical results.
 *
 * <p>Only inputs are sent. The receiver derives everything else again, which is deterministic.
 */
public final class JobCodec {

  private JobCodec() {}

  /** Returns a message that describes the job completely. */
  public static JobMessage encode(SimulationJob job) {
    return JobMessage.newBuilder()
        .setModel(encode(job.model()))
        .setPortfolio(encode(job.portfolio()))
        .setHorizonYears(job.horizonYears())
        .setConfidence(job.confidence())
        .setSeed(job.seed())
        .setPathCount(job.pathCount())
        .setBlockSize(job.blockSize())
        .build();
  }

  /**
   * Returns the job that a message describes.
   *
   * @throws IllegalArgumentException if the message does not describe a valid job
   */
  public static SimulationJob decode(JobMessage message) {
    return new SimulationJob(
        decode(message.getModel()),
        decode(message.getPortfolio()),
        message.getHorizonYears(),
        message.getConfidence(),
        message.getSeed(),
        message.getPathCount(),
        message.getBlockSize());
  }

  private static ModelMessage encode(GbmModel model) {
    ModelMessage.Builder builder = ModelMessage.newBuilder().addAllAssets(model.assets());
    int count = model.assets().size();
    for (int i = 0; i < count; i++) {
      builder.addDrifts(model.drift(i)).addVolatilities(model.volatility(i));
    }
    CorrelationCodec.encode(count, model::correlation, builder::addCorrelations);
    return builder.build();
  }

  private static GbmModel decode(ModelMessage message) {
    return new GbmModel(
        message.getAssetsList(),
        toArray(message.getDriftsList()),
        toArray(message.getVolatilitiesList()),
        CorrelationCodec.decode(message.getAssetsCount(), message.getCorrelationsList()));
  }

  private static double[] toArray(List<Double> values) {
    return values.stream().mapToDouble(Double::doubleValue).toArray();
  }

  private static PortfolioMessage encode(Portfolio portfolio) {
    PortfolioMessage.Builder builder =
        PortfolioMessage.newBuilder()
            .putAllPrices(portfolio.market().prices())
            .setRiskFreeRate(portfolio.market().riskFreeRate());
    portfolio.positions().forEach(position -> builder.addPositions(encode(position)));
    portfolio
        .pricingSettings()
        .ifPresent(settings ->
            builder.setPricingSettings(
                PricingSettingsMessage.newBuilder()
                    .setPaths(settings.paths())
                    .setSeed(settings.seed())));
    return builder.build();
  }

  private static Portfolio decode(PortfolioMessage message) {
    List<Position> positions = message.getPositionsList().stream().map(JobCodec::decode).toList();
    Market market = new Market(message.getPricesMap(), message.getRiskFreeRate());
    if (!message.hasPricingSettings()) {
      return new Portfolio(positions, market);
    }
    PricingSettingsMessage settings = message.getPricingSettings();
    return new Portfolio(
        positions, market, new PricingSettings(settings.getPaths(), settings.getSeed()));
  }

  private static PositionMessage encode(Position position) {
    PositionMessage.Builder builder = PositionMessage.newBuilder().setName(position.name());
    switch (position) {
      case LinearPosition linear ->
          builder.setLinear(
              LinearPositionMessage.newBuilder()
                  .setAsset(linear.asset())
                  .setMarketValue(linear.marketValue()));
      case EuropeanOption option ->
          builder.setEuropean(
              EuropeanOptionMessage.newBuilder()
                  .setAsset(option.asset())
                  .setType(encode(option.type()))
                  .setQuantity(option.quantity())
                  .setStrike(option.strike())
                  .setYearsToExpiry(option.yearsToExpiry())
                  .setImpliedVolatility(option.impliedVolatility()));
      case WorstOfOption option -> builder.setWorstOf(encode(option));
    }
    return builder.build();
  }

  private static WorstOfOptionMessage encode(WorstOfOption option) {
    WorstOfOptionMessage.Builder builder =
        WorstOfOptionMessage.newBuilder()
            .setType(encode(option.type()))
            .setNotional(option.notional())
            .setStrike(option.strike())
            .setYearsToExpiry(option.yearsToExpiry());
    for (Underlying underlying : option.underlyings()) {
      builder.addUnderlyings(
          UnderlyingMessage.newBuilder()
              .setAsset(underlying.asset())
              .setReferencePrice(underlying.referencePrice())
              .setImpliedVolatility(underlying.impliedVolatility()));
    }
    CorrelationCodec.encode(
        option.underlyings().size(), option::correlation, builder::addCorrelations);
    return builder.build();
  }

  private static Position decode(PositionMessage message) {
    String name = message.getName();
    return switch (message.getKindCase()) {
      case LINEAR ->
          new LinearPosition(
              name, message.getLinear().getAsset(), message.getLinear().getMarketValue());
      case EUROPEAN -> {
        EuropeanOptionMessage option = message.getEuropean();
        yield new EuropeanOption(
            name,
            option.getAsset(),
            decode(option.getType(), name),
            option.getQuantity(),
            option.getStrike(),
            option.getYearsToExpiry(),
            option.getImpliedVolatility());
      }
      case WORST_OF -> {
        WorstOfOptionMessage option = message.getWorstOf();
        yield new WorstOfOption(
            name,
            decode(option.getType(), name),
            option.getNotional(),
            option.getStrike(),
            option.getYearsToExpiry(),
            option.getUnderlyingsList().stream()
                .map(underlying ->
                    new Underlying(
                        underlying.getAsset(),
                        underlying.getReferencePrice(),
                        underlying.getImpliedVolatility()))
                .toList(),
            CorrelationCodec.decode(option.getUnderlyingsCount(), option.getCorrelationsList()));
      }
      case KIND_NOT_SET ->
          throw new IllegalArgumentException("Position " + name + " has no known kind");
    };
  }

  private static OptionTypeMessage encode(OptionType type) {
    return switch (type) {
      case CALL -> OptionTypeMessage.OPTION_TYPE_MESSAGE_CALL;
      case PUT -> OptionTypeMessage.OPTION_TYPE_MESSAGE_PUT;
    };
  }

  private static OptionType decode(OptionTypeMessage type, String position) {
    return switch (type) {
      case OPTION_TYPE_MESSAGE_CALL -> OptionType.CALL;
      case OPTION_TYPE_MESSAGE_PUT -> OptionType.PUT;
      case OPTION_TYPE_MESSAGE_UNSPECIFIED, UNRECOGNIZED ->
          throw new IllegalArgumentException(position + " must be a call or a put");
    };
  }
}
