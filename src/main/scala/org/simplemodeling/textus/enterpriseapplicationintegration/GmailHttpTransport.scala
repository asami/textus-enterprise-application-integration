package org.simplemodeling.textus.enterpriseapplicationintegration

import java.net.URI
import javax.net.ssl.HttpsURLConnection
import scala.util.{Try, Using}

/** A production GET transport. The installed host owns token lookup and account authorization. */
/**
  * @since   Nov. 27, 2026
  * @version Nov. 27, 2026
  */
final class GmailHttpTransport(credentials: GmailHttpTransport.ReadOnlyCredentials) extends GmailReadClient.Transport {
  import GmailReadClient.Error

  override def get(source: GmailSource, uri: URI, maxResponseBytes: Int): Either[Error, Array[Byte]] =
    if (maxResponseBytes < 1 || maxResponseBytes == Int.MaxValue ||
        uri.getScheme != "https" || uri.getHost != "gmail.googleapis.com" || uri.getPort != -1 ||
        Option(uri.getUserInfo).isDefined || Option(uri.getFragment).isDefined ||
        !uri.getRawPath.matches("/gmail/v1/users/me/(messages(/[A-Za-z0-9_-]+)?|threads/[A-Za-z0-9_-]+)"))
      Left(Error.InvalidRequest)
    else credentials.resolve(source).flatMap(token => _request(uri, token, maxResponseBytes))

  private def _request(uri: URI, token: String, maximum: Int): Either[Error, Array[Byte]] =
    Try {
      val connection = uri.toURL.openConnection().asInstanceOf[HttpsURLConnection]
      try {
        connection.setRequestMethod("GET")
        connection.setInstanceFollowRedirects(false)
        connection.setConnectTimeout(10000)
        connection.setReadTimeout(15000)
        connection.setRequestProperty("Authorization", "Bearer " + token)
        connection.setRequestProperty("Accept", "application/json")
        connection.getResponseCode match {
          case 200 if connection.getContentLengthLong > maximum => Left(Error.BudgetExceeded)
          case 200 =>
            val bytes = Using.resource(connection.getInputStream)(_.readNBytes(maximum + 1))
            Either.cond(bytes.length <= maximum, bytes, Error.BudgetExceeded)
          case 401 | 403 => Left(Error.NotAuthorized)
          case _ => Left(Error.Unavailable)
        }
      } finally connection.disconnect()
    }.toEither.left.map(_ => Error.Unavailable).flatten
}

object GmailHttpTransport {
  /** Resolve a read-only token only for the authorized configured account. */
  trait ReadOnlyCredentials {
    def resolve(source: GmailSource): Either[GmailReadClient.Error, String]
  }
}
