import org.gradle.api.provider.Property

/**
 * The Maven coordinates a project publishes.
 *
 * The verification tasks read the coordinates from this model instead of assuming the coordinates
 * of the template's sample library.
 */
public abstract class PublishedCoordinates {
    /** The group of the published artifacts. */
    public abstract val group: Property<String>

    /** The artifact name of the published artifacts. */
    public abstract val artifact: Property<String>

    /** The version of the published artifacts. */
    public abstract val version: Property<String>
}
