package qesm.project.xml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.validation.Schema;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.bind.ValidationEvent;
import qesm.project.xml.exception.InvalidUuidFormatException;
import qesm.project.xml.exception.XmlLoadingException;
import qesm.project.xml.graph.dto.AttackGraphXml;
import qesm.project.xml.scenario.dto.AttackScenarioXml;

public class XmlHelper {
	
	private static final JAXBContext CTX = createContext();
	
	public static JAXBContext createContext() {
		try {
			return JAXBContext.newInstance(
				AttackGraphXml.class,
				AttackScenarioXml.class
			);
		} catch (JAXBException e) {
			throw new ExceptionInInitializerError(e);
		}
	}
	
	public static <T> T unmarshal(Path file, Class<T> type) throws XmlLoadingException {
		return unmarshal(file, type, null);
	}
	
	public static <T> T unmarshal(Path file, Class<T> type, Schema schema) throws XmlLoadingException {
		try {
			Unmarshaller unmarshaller = CTX.createUnmarshaller();
			if (schema != null) {
				unmarshaller.setSchema(schema);
				unmarshaller.setEventHandler(event -> event.getSeverity() < ValidationEvent.ERROR);
			}
			
			Object root;
			try (InputStream in = Files.newInputStream(file)) {
				root = unmarshaller.unmarshal(in);
			}
			if (!type.isInstance(root)) {
				throw new XmlLoadingException("XML is not valid: " + file.getFileName() + ", expected <" + type.getSimpleName() + ">, found <" + root.getClass().getSimpleName() + ">");
			}
			return type.cast(root);
		} catch (IOException | JAXBException e) {
			throw new XmlLoadingException("XML is not valid: " + file.getFileName(), e);
		}
	}
	
	public static UUID parseUuid(String raw) throws InvalidUuidFormatException {
		try {
			return UUID.fromString(raw.trim().toLowerCase());
		} catch (IllegalArgumentException | NullPointerException e) {
			throw new InvalidUuidFormatException(raw, e);
		}
	}

	/**
	 * Reads the local name of the root XML element without loading the entire document.
	 *
	 * @param file path to the XML document
	 * @return root element local name
	 * @throws XmlLoadingException if the file cannot be read, is malformed, or is empty
	 */
	public static String readRootElementName(Path file) throws XmlLoadingException {
		XMLInputFactory factory = XMLInputFactory.newInstance();
		factory.setProperty(XMLInputFactory.SUPPORT_DTD, Boolean.FALSE);
		factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, Boolean.FALSE);
		try (InputStream in = Files.newInputStream(file)) {
			XMLStreamReader reader = factory.createXMLStreamReader(in);
			try {
				while (reader.hasNext()) {
					if (reader.next() == XMLStreamConstants.START_ELEMENT) {
						return reader.getLocalName();
					}
				}
			} finally {
				reader.close();
			}
		} catch (IOException | XMLStreamException e) {
			throw new XmlLoadingException("XML is not valid: " + file.getFileName(), e);
		}
		throw new XmlLoadingException("Empty XML document: " + file.getFileName());
	}
}
